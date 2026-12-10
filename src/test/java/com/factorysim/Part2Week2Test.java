package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.PickTourSolver;
import com.factorysim.part2.PickerAssigner;
import com.factorysim.part2.SShapeBaseline;
import com.factorysim.part2.TripBuilder;
import com.factorysim.part2.WarehousePathfinder;
import com.factorysim.part3.CityGraph;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [M2-2.1, M2-2.2, M2-2.3] Week-2 verification gates for Member 2:
 *  - M2-2.1 DoD: A* matches exact BFS on 100% of grid pairs while expanding fewer cells;
 *                handles blocked aisles & cache invalidation cleanly.
 *  - M2-2.2 DoD: 2-Opt <= NN on 100% of batches; beats S-Shape baseline;
 *                Zone Batching + Least-Loaded respects carryCap, zero duplicates, beats Round-Robin FIFO.
 *  - M2-2.3 DoD: 0/1 Knapsack DP >= Greedy on 100 random trials + trap case;
 *                Angular Sweep orders monotonically by polar angle and partitions compactly.
 */
class Part2Week2Test {

    @Test
    void aStarMatchesExactBfsOn100PercentOfGridPairsWithFewerExpansions() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        WarehousePathfinder pf = new WarehousePathfinder();

        List<GridPos> samplePoints = new ArrayList<>();
        samplePoints.add(grid.getDockPos());
        List<ShelfSlot> shelves = grid.getShelves();
        for (int i = 0; i < shelves.size(); i += 3) {
            samplePoints.add(shelves.get(i).getAccessTile());
        }

        StatsCounter aStarStats = new StatsCounter();
        StatsCounter bfsStats = new StatsCounter();
        int pairsTested = 0;

        for (int i = 0; i < samplePoints.size(); i++) {
            for (int j = i + 1; j < samplePoints.size(); j++) {
                GridPos a = samplePoints.get(i);
                GridPos b = samplePoints.get(j);

                List<GridPos> aStarPath = pf.findShortestPath(grid, a, b, aStarStats);
                List<GridPos> bfsPath = pf.findShortestPathBfs(grid, a, b, bfsStats);

                assertFalse(aStarPath.isEmpty(), () -> "Expected path between " + a + " and " + b);
                assertEquals(bfsPath.size(), aStarPath.size(),
                        () -> "A* length != BFS length between " + a + " and " + b);
                assertEquals(a, aStarPath.get(0));
                assertEquals(b, aStarPath.get(aStarPath.size() - 1));

                for (int k = 0; k + 1 < aStarPath.size(); k++) {
                    GridPos u = aStarPath.get(k);
                    GridPos v = aStarPath.get(k + 1);
                    assertEquals(1, u.manhattanTo(v), "Non-adjacent step in A* path");
                    assertTrue(grid.isWalkable(v), "A* stepped onto non-walkable tile " + v);
                }
                pairsTested++;
            }
        }

        assertTrue(pairsTested >= 200);
        assertTrue(aStarStats.nodesExpanded < bfsStats.nodesExpanded,
                () -> "Expected A* (" + aStarStats.nodesExpanded + ") < BFS (" + bfsStats.nodesExpanded + ")");

        GridPos s1 = new GridPos(3, 2);
        GridPos s2 = new GridPos(3, 4);
        int openDist = pf.shortestDistance(grid, s1, s2, new StatsCounter());
        assertEquals(2, openDist);

        grid.blockAisle(new GridPos(3, 3));
        pf.invalidateCache();
        int detourDist = pf.shortestDistance(grid, s1, s2, new StatsCounter());
        assertTrue(detourDist > openDist && detourDist < Integer.MAX_VALUE,
                () -> "Expected legal detour > 2, got " + detourDist);
    }

    @Test
    void twoOptNeverWorseThanNearestNeighborAndBeatsSShapeBaseline() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        WarehousePathfinder pf = new WarehousePathfinder();
        PickTourSolver solver = new PickTourSolver();
        SShapeBaseline sShape = new SShapeBaseline();
        List<ShelfSlot> shelves = grid.getShelves();

        Random rng = new Random(2026L);
        int totalTwoOpt = 0;
        int totalSShape = 0;
        int strictTwoOptImprovements = 0;

        for (int trial = 0; trial < 30; trial++) {
            int k = 5 + rng.nextInt(8);
            List<ShelfSlot> shuffled = new ArrayList<>(shelves);
            Collections.shuffle(shuffled, rng);

            List<StockAllocation> stops = new ArrayList<>();
            List<GridPos> pickTiles = new ArrayList<>();
            for (int i = 0; i < k; i++) {
                ShelfSlot slot = shuffled.get(i);
                stops.add(new StockAllocation(slot.getSlotId(), slot.getAccessTile(), "SKU-X", "CR-" + trial + "-" + i, 1, 500));
                pickTiles.add(slot.getAccessTile());
            }

            StatsCounter stats = new StatsCounter();
            PickTourSolver.TourPlan plan = solver.planPickerTour(grid, grid.getDockPos(), stops, pf, stats);
            SShapeBaseline.SShapeResult base = sShape.evaluateSShapeTour(grid, grid.getDockPos(), pickTiles, pf, new StatsCounter());

            assertEquals(k, plan.orderedStops().size());
            assertFalse(plan.fullTilePath().isEmpty());
            assertTrue(plan.twoOptSteps() <= plan.nearestNeighborSteps(),
                    () -> "Trial " + trial + ": 2-Opt (" + plan.twoOptSteps() + ") > NN (" + plan.nearestNeighborSteps() + ")");
            if (plan.twoOptSteps() < plan.nearestNeighborSteps()) {
                strictTwoOptImprovements++;
            }

            totalTwoOpt += plan.twoOptSteps();
            totalSShape += base.totalWalkSteps();
        }

        assertTrue(strictTwoOptImprovements > 0, "Expected 2-Opt to strictly improve over NN on at least one batch");
        assertTrue(totalTwoOpt < totalSShape,
                () -> "Expected A*+2-Opt (" + totalTwoOpt + ") < S-Shape (" + totalSShape + ")");
    }

    @Test
    void pickerAssignerZoneBatchingRespectsCapacityNoDuplicatesAndBeatsRoundRobin() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        WarehousePathfinder pf = new WarehousePathfinder();
        PickTourSolver solver = new PickTourSolver();
        PickerAssigner assigner = new PickerAssigner();

        // Paired West/East arrival order so Round-Robin mixes both wings across both pickers
        List<StockAllocation> picks = List.of(
                new StockAllocation("S-001", new GridPos(3, 2),  "SKU-A01", "C1",  1, 400),
                new StockAllocation("S-013", new GridPos(5, 2),  "SKU-B01", "C2",  1, 400),
                new StockAllocation("S-012", new GridPos(3, 21), "SKU-D01", "C3",  1, 400),
                new StockAllocation("S-024", new GridPos(5, 21), "SKU-A02", "C4",  1, 400),
                new StockAllocation("S-025", new GridPos(7, 2),  "SKU-C01", "C5",  1, 400),
                new StockAllocation("S-037", new GridPos(9, 2),  "SKU-D02", "C6",  1, 400),
                new StockAllocation("S-036", new GridPos(7, 21), "SKU-B02", "C7",  1, 400),
                new StockAllocation("S-048", new GridPos(9, 21), "SKU-C02", "C8",  1, 400),
                new StockAllocation("S-049", new GridPos(11, 2), "SKU-A03", "C9",  1, 400),
                new StockAllocation("S-060", new GridPos(11, 21),"SKU-D03", "C10", 1, 400)
        );

        List<Picker> proposedPickers = List.of(
                new Picker("P1", grid.getDockPos(), 5),
                new Picker("P2", grid.getDockPos(), 5)
        );
        PickerAssigner.AssignmentResult propRes = assigner.assignZoneBatchedLeastLoaded(proposedPickers, picks, grid);
        assertTrue(propRes.unassigned().isEmpty());

        Set<String> seenCrates = new HashSet<>();
        int proposedTotalWalk = 0;
        for (Picker p : proposedPickers) {
            assertTrue(p.getRemainingStops().size() <= p.getCarryCap());
            for (StockAllocation s : p.getRemainingStops()) {
                assertTrue(seenCrates.add(s.crateId()), "Duplicate assignment of crate " + s.crateId());
            }
            proposedTotalWalk += solver.planPickerTour(grid, grid.getDockPos(), p.getRemainingStops(), pf, new StatsCounter()).twoOptSteps();
        }
        assertEquals(10, seenCrates.size());

        List<Picker> rrPickers = List.of(
                new Picker("P1", grid.getDockPos(), 5),
                new Picker("P2", grid.getDockPos(), 5)
        );
        assigner.assignRoundRobinFifo(rrPickers, picks);
        int rrTotalWalk = 0;
        for (Picker p : rrPickers) {
            rrTotalWalk += solver.planPickerTour(grid, grid.getDockPos(), p.getRemainingStops(), pf, new StatsCounter()).twoOptSteps();
        }

        assertTrue(proposedTotalWalk < rrTotalWalk,
                () -> "Expected Zone Batching (" + proposedTotalWalk + ") < Round-Robin (" + rrTotalWalk + ")");

        List<Picker> tinyFleet = List.of(new Picker("P1", grid.getDockPos(), 3));
        PickerAssigner.AssignmentResult overflowRes = assigner.assignZoneBatchedLeastLoaded(tinyFleet, picks, grid);
        assertEquals(3, tinyFleet.get(0).getRemainingStops().size());
        assertEquals(7, overflowRes.unassigned().size());
    }

    @Test
    void knapsackDpNeverWorseThanGreedyAcross100RandomTrialsAndBeatsTrapCase() {
        TripBuilder tb = new TripBuilder();
        StatsCounter stats = new StatsCounter();

        List<Order> trap = List.of(
                new Order("O1", 1, 50, 10, 60.0, 6, 4, List.of(new OrderLine("SKU-A01", 1))),
                new Order("O2", 1, 50, 20, 45.0, 5, 4, List.of(new OrderLine("SKU-A02", 1))),
                new Order("O3", 1, 50, 30, 45.0, 5, 4, List.of(new OrderLine("SKU-A03", 1)))
        );
        double trapDp = tb.selectOrdersKnapsackDp(trap, 10, stats).stream().mapToDouble(Order::getPriorityValue).sum();
        double trapGreedy = tb.selectOrdersGreedyBaseline(trap, 10).stream().mapToDouble(Order::getPriorityValue).sum();
        assertEquals(90.0, trapDp, 1e-6);
        assertEquals(60.0, trapGreedy, 1e-6);

        int strictWins = 0;
        for (int seed = 1; seed <= 100; seed++) {
            Random rng = new Random(seed * 7919L);
            int n = 6 + rng.nextInt(15);
            int cap = 12 + rng.nextInt(29);
            List<Order> candidates = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int w = 2 + rng.nextInt(10);
                double v = 10.0 + rng.nextInt(91);
                candidates.add(new Order("R-" + seed + "-" + i, 1, 100, i + 1, v, w, w, List.of()));
            }

            List<Order> dpChosen = tb.selectOrdersKnapsackDp(candidates, cap, stats);
            List<Order> greedyChosen = tb.selectOrdersGreedyBaseline(candidates, cap);

            int dpWeight = dpChosen.stream().mapToInt(Order::getTotalWeight).sum();
            int greedyWeight = greedyChosen.stream().mapToInt(Order::getTotalWeight).sum();
            assertTrue(dpWeight <= cap, "DP exceeded capacity on seed " + seed);
            assertTrue(greedyWeight <= cap, "Greedy exceeded capacity on seed " + seed);

            double dpVal = dpChosen.stream().mapToDouble(Order::getPriorityValue).sum();
            double greedyVal = greedyChosen.stream().mapToDouble(Order::getPriorityValue).sum();
            assertTrue(dpVal + 1e-9 >= greedyVal,
                    () -> "Seed " + seed + ": DP (" + dpVal + ") < Greedy (" + greedyVal + ")");
            if (dpVal > greedyVal + 1e-9) {
                strictWins++;
            }
        }
        assertTrue(strictWins > 0, "Expected Knapsack DP to strictly beat Greedy on multiple random trials");
        assertTrue(stats.dpStates > 0);
    }

    @Test
    void angularSweepSortsByPolarAngleAndPartitionsIntoCompactWedges() {
        CityGraph city = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        List<Order> orders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        TripBuilder tb = new TripBuilder();

        List<Order> swept = tb.sortByPolarAngle(orders, city);
        assertEquals(orders.size(), swept.size());

        double prevAngle = -1.0;
        for (Order o : swept) {
            double angle = tb.polarAngleFromDepot(o, city);
            assertTrue(angle + 1e-9 >= prevAngle, "Polar angles not sorted monotonically");
            prevAngle = angle;
        }

        List<List<Order>> sectors = tb.clusterByAngularSweep(orders, city, 2);
        assertEquals(2, sectors.size());
        assertEquals(orders.size(), sectors.get(0).size() + sectors.get(1).size());

        List<Vehicle> tightFleet = List.of(
                new Vehicle("VAN-1", 20, 20, 0),
                new Vehicle("VAN-2", 20, 20, 0)
        );
        TripBuilder.TripBuildResult res = tb.buildFleetTrips(orders, tightFleet, city, true, 15, new StatsCounter());
        assertEquals(2, res.trips().size());
        int assignedOrders = 0;
        for (Trip t : res.trips()) {
            assertTrue(t.totalWeight() <= t.vehicle().getWeightCap());
            assignedOrders += t.assignedOrders().size();
        }
        assertEquals(orders.size(), assignedOrders + res.deferredOrders().size());
        assertFalse(res.deferredOrders().isEmpty(), "Expected some orders deferred under tight 20+20 weight cap");
    }
}
