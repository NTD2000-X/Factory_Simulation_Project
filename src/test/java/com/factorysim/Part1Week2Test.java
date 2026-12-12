package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.io.SeededGenerator;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.CargoSorter;
import com.factorysim.part1.DockDistanceMap;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.Part1Validator;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part1Week2Test {
    @Test
    void mergeSortAndRadixSortProduceIdenticalStableOutputOn10kCrates() {
        SeededGenerator gen = new SeededGenerator(42L);
        List<Crate> crates = gen.generateCrates(10_000, 1, 20);

        CargoSorter sorter = new CargoSorter();
        StatsCounter mergeStats = new StatsCounter();
        StatsCounter radixStats = new StatsCounter();

        List<Crate> mergeOut = sorter.mergeSort(crates, mergeStats);
        List<Crate> radixOut = sorter.countingRadixSort(crates, radixStats);

        assertEquals(mergeOut, radixOut, "Radix Sort must match Merge Sort exactly including tie stability");
        assertTrue(mergeStats.comparisons > 0, "Merge Sort must track element comparisons");
        assertEquals(0, radixStats.comparisons, "Radix Sort should perform 0 element comparisons");

        List<Crate> reversed = new ArrayList<>(mergeOut);
        Collections.reverse(reversed);
        assertEquals(sorter.mergeSort(reversed, new StatsCounter()),
                sorter.countingRadixSort(reversed, new StatsCounter()));
    }

    @Test
    void bfsDockDistancesAreExactAndUpdateOnAisleBlock() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        DockDistanceMap bfs = new DockDistanceMap();
        bfs.recompute(grid);

        ShelfSlot s055 = grid.getShelves().stream()
                .filter(s -> s.getSlotId().equals("S-055"))
                .findFirst()
                .orElseThrow();
        assertEquals(5, s055.getDistanceToDock());

        grid.blockAisle(new GridPos(11, 14));
        bfs.recompute(grid);
        assertEquals(Integer.MAX_VALUE, s055.getDistanceToDock());
    }

    @Test
    void proposedBestFitAndSegTreeBeatFirstFitBaselineOnDemoSmall() {
        List<CargoBatch> batches = ScenarioLoader.loadCargoBatches("/scenarios/demo_small/catalog_and_cargo.csv");
        assertEquals(2, batches.size());

        // 1. Baseline: Arrival Order + First-Fit
        WarehouseGrid baseGrid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl baselineEngine = new InboundEngineImpl(baseGrid);
        baselineEngine.setSortMode(InboundEngineImpl.SortMode.ARRIVAL_ORDER);
        baselineEngine.setPackingMode(InboundEngineImpl.PackingMode.FIRST_FIT);

        StatsCounter baseStats = new StatsCounter();
        double baseWeightedDist = 0.0;
        int baseRejected = 0;
        for (CargoBatch b : batches) {
            var rep = baselineEngine.receive(b, b.arrivalTick(), baseStats);
            baseWeightedDist += rep.weightedPickDistance();
            baseRejected += rep.rejectedCount();
        }

        // 2. Proposed: Radix Sort + Best-Fit TreeMap
        WarehouseGrid treeGrid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl treeEngine = new InboundEngineImpl(treeGrid);
        treeEngine.setSortMode(InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);
        treeEngine.setPackingMode(InboundEngineImpl.PackingMode.BEST_FIT_TREEMAP);

        StatsCounter treeStats = new StatsCounter();
        double treeWeightedDist = 0.0;
        int treeRejected = 0;
        for (CargoBatch b : batches) {
            var rep = treeEngine.receive(b, b.arrivalTick(), treeStats);
            treeWeightedDist += rep.weightedPickDistance();
            treeRejected += rep.rejectedCount();
        }

        // 3. Proposed: Radix Sort + Closest Segment Tree
        WarehouseGrid segGrid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl segEngine = new InboundEngineImpl(segGrid);
        segEngine.setSortMode(InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);
        segEngine.setPackingMode(InboundEngineImpl.PackingMode.CLOSEST_SEGTREE);

        StatsCounter segStats = new StatsCounter();
        double segWeightedDist = 0.0;
        int segRejected = 0;
        for (CargoBatch b : batches) {
            var rep = segEngine.receive(b, b.arrivalTick(), segStats);
            segWeightedDist += rep.weightedPickDistance();
            segRejected += rep.rejectedCount();
        }

        assertTrue(treeWeightedDist < baseWeightedDist,
                "Best-Fit TreeMap should reduce popularity-weighted pick distance vs First-Fit");
        assertTrue(segWeightedDist < baseWeightedDist,
                "Closest Segment Tree should reduce popularity-weighted pick distance vs First-Fit");
        assertTrue(treeStats.treeQueries < baseStats.shelvesScanned,
                "TreeMap lookups should be far fewer than First-Fit shelf scans");

        Part1Validator validator = new Part1Validator();
        ValidationReport rBase = validator.verify(baseGrid, 30, baseRejected);
        ValidationReport rTree = validator.verify(treeGrid, 30, treeRejected);
        ValidationReport rSeg = validator.verify(segGrid, 30, segRejected);

        assertTrue(rBase.isValid(), () -> "Baseline violations: " + rBase.getViolations());
        assertTrue(rTree.isValid(), () -> "TreeMap violations: " + rTree.getViolations());
        assertTrue(rSeg.isValid(), () -> "SegTree violations: " + rSeg.getViolations());
    }

    @Test
    void atomicStockReservationPreventsDoubleBooking() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl engine = new InboundEngineImpl(grid);
        engine.receive(new CargoBatch("B1", "TRK-1", 1, List.of(
                new Crate("C-ONLY", "SKU-A01", 3, 9, 0, 5, 400, 1)
        )), 1, new StatsCounter());

        List<StockAllocation> alloc1 = engine.findStock("SKU-A01", 1, grid.getDockPos());
        assertEquals(1, alloc1.size());
        assertTrue(engine.reserveStock("ORD-1", alloc1));

        assertTrue(engine.findStock("SKU-A01", 1, grid.getDockPos()).isEmpty());
        assertFalse(engine.reserveStock("ORD-2", alloc1));

        engine.releaseReservation("ORD-1");
        assertEquals(1, engine.findStock("SKU-A01", 1, grid.getDockPos()).size());
    }
}
