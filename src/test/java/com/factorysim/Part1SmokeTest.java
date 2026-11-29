package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.CapacitySegmentTree;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.Part1Validator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part1SmokeTest {
    @Test
    void loadsDemoWarehouseAndPassesPart1Validator() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl engine = new InboundEngineImpl(grid);
        StatsCounter stats = new StatsCounter();

        CargoBatch batch = new CargoBatch("B1", "TRK-1", 1, List.of(
                new Crate("C1", "SKU-A01", 4, 12, 0, 5, 300, 1),
                new Crate("C2", "SKU-B01", 3, 9, 1, 4, 310, 1)
        ));
        var report = engine.receive(batch, 1, stats);
        assertEquals(2, report.placedCount());

        ValidationReport val = new Part1Validator().verify(grid, 2, report.rejectedCount());
        assertTrue(val.isValid(), () -> "Violations: " + val.getViolations());

        CapacitySegmentTree segTree = new CapacitySegmentTree(grid.getShelves());
        assertTrue(segTree.queryLeftmostFitting(5, stats) >= 0);
    }
}
