package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.BenchmarkRunner;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.InventoryIndex;
import com.factorysim.part1.Part1Validator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part1ValidatorAndBenchmarkTest {
    @Test
    void fefoIndexReturnsEarliestExpiryFirst() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl engine = new InboundEngineImpl(grid);

        engine.receive(new CargoBatch("B-FEFO", "TRK-F", 1, List.of(
                new Crate("C-LATE", "SKU-MILK", 2, 4, 0, 5, 500, 1),
                new Crate("C-EARLY", "SKU-MILK", 2, 4, 0, 5, 120, 1),
                new Crate("C-MID", "SKU-MILK", 2, 4, 0, 5, 300, 1)
        )), 1, new StatsCounter());

        InventoryIndex idx = engine.getInventoryIndex();
        StockAllocation first = idx.peekEarliestExpiry("SKU-MILK");
        assertEquals("C-EARLY", first.crateId());
        assertEquals(120, first.expiryTick());
    }

    @Test
    void validatorPassesWithIndexParityCheck() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        List<CargoBatch> batches = ScenarioLoader.loadCargoBatches("/scenarios/demo_small/catalog_and_cargo.csv");
        InboundEngineImpl engine = new InboundEngineImpl(grid);

        int totalIn = 0;
        int totalRejected = 0;
        for (CargoBatch b : batches) {
            totalIn += b.crates().size();
            totalRejected += engine.receive(b, b.arrivalTick(), new StatsCounter()).rejectedCount();
        }

        ValidationReport rep = new Part1Validator().verify(grid, engine.getInventoryIndex(), totalIn, totalRejected);
        assertTrue(rep.isValid(), () -> "Violations: " + rep.getViolations());
    }

    @Test
    void benchmarkRunnerExportsValidCsv(@TempDir Path tempDir) throws Exception {
        Path csv = tempDir.resolve("p1_bench.csv");
        new BenchmarkRunner(42L).runPart1Suite(csv);
        assertTrue(Files.exists(csv));
        List<String> lines = Files.readAllLines(csv);
        assertTrue(lines.size() > 10);
        assertTrue(lines.get(0).startsWith("module,algorithm,input_size"));
    }
}
