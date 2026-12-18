package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.Part2BenchmarkSuite;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.Part2Validator;
import com.factorysim.part2.PickTourSolver;
import com.factorysim.part2.TripBuilder;
import com.factorysim.part2.WarehousePathfinder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [M2-4.1, M2-4.2, M2-4.3] Week-4 extension verification gate for Member 2:
 *  - Held-Karp exact DP <= 2-Opt <= NN across k = 4..10 batches
 *  - Live Rush Order Cheapest Insertion (zero teleportation, respects carryCap)
 *  - Live Blocked-Aisle Incremental Replanning mid-tour (never steps on blocked tile, finishes all picks)
 *  - Dual Weight + Volume 2D Knapsack DP >= 2D Greedy across 30 seeded trials
 *  - Part2BenchmarkSuite exports valid standardized CSV rows
 */
class Part2Week4Test {

    @Test
    void heldKarpExactOracleIsAlwaysOptimalAndNeverWorseThanTwoOpt() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        WarehousePathfinder pf = new WarehousePathfinder();
        PickTourSolver solver = new PickTourSolver();
        Random rng = new Random(404L);

        for (int k : new int[]{4, 6, 8, 10}) {
            List<ShelfSlot> shuffled = new ArrayList<>(grid.getShelves());
            Collections.shuffle(shuffled, rng);

            List<GridPos> pts = new ArrayList<>(k + 1);
            pts.add(grid.getDockPos());
            for (int i = 0; i < k; i++) {
                pts.add(shuffled.get(i).getAccessTile());
            }

            int[][] dm = pf.computeDistanceMatrix(grid, pts, new StatsCounter());
            StatsCounter hkStats = new StatsCounter();
            PickTourSolver.HeldKarpResult hk = solver.solveHeldKarpWithTour(dm, hkStats);

            List<Integer> nnTour = solver.solveNearestNeighbor(dm, new StatsCounter());
            int nnDist = solver.tourDistance(nnTour, dm);
            List<Integer> twoOptTour = solver.improveWithTwoOpt(nnTour, dm, new StatsCounter());
            int twoOptDist = solver.tourDistance(twoOptTour, dm);

            assertEquals(k + 1, hk.optimalTour().size());
            assertEquals(hk.optimalDistance(), solver.tourDistance(hk.optimalTour(), dm));
            assertTrue(hk.optimalDistance() <= twoOptDist,
                    () -> "k=" + k + ": Held-Karp (" + hk.optimalDistance() + ") > 2-Opt (" + twoOptDist + ")");
            assertTrue(twoOptDist <= nnDist);
            assertTrue(hkStats.dpStates > 0);
        }
    }

    @Test
    void blockedAisleMidTourReplansCleanlyWithoutTeleportationAndCompletesAllPicks() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        FulfillmentEngineImpl engine = new FulfillmentEngineImpl(inbound, 2);

        List<Order> sampleOrders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        engine.submitOrder(sampleOrders.get(0), 1);
        engine.submitOrder(sampleOrders.get(1), 1);

        StatsCounter stats = new StatsCounter();
        // Advance 4 ticks so pickers leave the dock
        for (int t = 1; t <= 4; t++) {
            engine.stepPickers(t, stats);
        }

        // Find the next tile directly in front of Picker 1 and block it mid-tour!
        Picker p1 = engine.getPickers().get(0);
        List<GridPos> p1Path = engine.getCurrentTilePath(p1.getPickerId());
        int cursor = engine.getActivePathCursor(p1.getPickerId());
        GridPos blockedTile = null;
        for (int idx = cursor + 1; idx < p1Path.size(); idx++) {
            GridPos cand = p1Path.get(idx);
            if (!cand.equals(grid.getDockPos()) && !cand.equals(p1.getCurrentPos())) {
                boolean occupiedByOther = false;
                for (Picker other : engine.getPickers()) {
                    if (other.getCurrentPos().equals(cand)) occupiedByOther = true;
                }
                if (!occupiedByOther) {
                    blockedTile = cand;
                    break;
                }
            }
        }

        if (blockedTile != null) {
            engine.onAisleBlocked(blockedTile, 5, stats);
            assertTrue(grid.getBlockedCells().contains(blockedTile));
        }

        // Continue simulation until both orders complete at dock
        int tick = 5;
        while (tick < 400 && (engine.getReadyOrders().size() < 2 || engine.hasActiveWork())) {
            tick++;
            engine.stepPickers(tick, stats);
        }

        assertEquals(2, engine.getReadyOrders().size(), "Both orders must complete despite blocked aisle");
        if (blockedTile != null) {
            GridPos finalBlocked = blockedTile;
            for (FulfillmentEngineImpl.PickerMove mv : engine.getMoveHistory()) {
                if (mv.tick() > 5) {
                    assertFalse(mv.to().equals(finalBlocked), "Picker stepped onto blocked tile " + finalBlocked);
                }
            }
        }

        ValidationReport val = new Part2Validator().verifyEngineState(engine);
        assertTrue(val.isValid(), () -> "Validator violations after aisle block: " + val.getViolations());
    }

    @Test
    void rushOrderCheapestInsertionIntegratesLiveWithoutViolations() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        FulfillmentEngineImpl engine = new FulfillmentEngineImpl(inbound, 2);

        List<Order> sampleOrders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        engine.submitOrder(sampleOrders.get(0), 1);

        StatsCounter stats = new StatsCounter();
        for (int t = 1; t <= 3; t++) {
            engine.stepPickers(t, stats);
        }

        // Inject rush order mid-run via Cheapest Insertion
        Order rush = new Order("RUSH-TEST", 4, 50, 33, 99.0, 4, 3, List.of(new OrderLine("SKU-C01", 1)));
        Order.OrderState st = engine.submitRushOrder(rush, 4, stats);
        assertEquals(Order.OrderState.PICKING, st);

        int tick = 4;
        while (tick < 400 && (engine.getReadyOrders().size() < 2 || engine.hasActiveWork())) {
            tick++;
            engine.stepPickers(tick, stats);
        }

        assertEquals(2, engine.getReadyOrders().size(), "Both regular and rush order must complete at dock");
        ValidationReport val = new Part2Validator().verifyEngineState(engine);
        assertTrue(val.isValid(), () -> "Validator violations after rush insertion: " + val.getViolations());
    }

    @Test
    void dualCapacityKnapsackRespectsWeightAndVolumeAndNeverLosesToGreedy() {
        TripBuilder tb = new TripBuilder();
        StatsCounter stats = new StatsCounter();

        int strictWins = 0;
        for (int seed = 1; seed <= 30; seed++) {
            Random rng = new Random(seed * 9973L);
            int n = 10;
            int wCap = 20;
            int vCap = 16;
            List<Order> orders = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int w = 2 + rng.nextInt(8);
                int v = 2 + rng.nextInt(7);
                double prio = 15.0 + rng.nextInt(85);
                orders.add(new Order("D-" + seed + "-" + i, 1, 100, i + 1, prio, w, v, List.of()));
            }

            List<Order> dp = tb.selectOrdersDualCapacityKnapsackDp(orders, wCap, vCap, stats);
            List<Order> gr = tb.selectOrdersDualCapacityGreedyBaseline(orders, wCap, vCap);

            assertTrue(dp.stream().mapToInt(Order::getTotalWeight).sum() <= wCap);
            assertTrue(dp.stream().mapToInt(Order::getTotalVolume).sum() <= vCap);
            assertTrue(gr.stream().mapToInt(Order::getTotalWeight).sum() <= wCap);
            assertTrue(gr.stream().mapToInt(Order::getTotalVolume).sum() <= vCap);

            double dpVal = dp.stream().mapToDouble(Order::getPriorityValue).sum();
            double grVal = gr.stream().mapToDouble(Order::getPriorityValue).sum();
            assertTrue(dpVal + 1e-6 >= grVal);
            if (dpVal > grVal + 1e-6) strictWins++;
        }
        assertTrue(strictWins > 0, "Expected 2D Knapsack DP to beat 2D Greedy on multiple trials");
    }

    @Test
    void part2BenchmarkSuiteExportsStandardizedCsv(@TempDir Path tempDir) throws Exception {
        Part2BenchmarkSuite suite = new Part2BenchmarkSuite(42L);
        Path csv = suite.runAndExport(tempDir, true);
        assertTrue(Files.exists(csv));
        List<String> lines = Files.readAllLines(csv);
        assertTrue(lines.size() >= 10, "Expected header + benchmark rows, got " + lines.size());
        assertTrue(lines.get(0).startsWith("module,algorithm,input_size,seed,"));
    }
}
