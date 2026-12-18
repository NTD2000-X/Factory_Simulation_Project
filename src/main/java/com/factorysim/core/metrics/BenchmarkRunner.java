package com.factorysim.core.metrics;

import com.factorysim.core.io.SeededGenerator;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.CargoSorter;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.Part1Validator;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * [M1-4.2] Automated multi-scale CSV benchmark harness producing RFC-4180 CSVs
 * for Report Section 6 charts and Tab 4 visualization.
 */
public class BenchmarkRunner {
    private static final String CSV_HEADER =
            "module,algorithm,input_size,seed,wall_time_ms,p50_ms,p95_ms,op_count,quality_metric,baseline_gap_pct,validator_pass";

    private final long seed;

    public BenchmarkRunner(long seed) {
        this.seed = seed;
    }

<<<<<<< Updated upstream
    public void runAll() {
        Path outDir = Path.of("benchmarks", "results");
        try {
            Files.createDirectories(outDir);
            Path csvFile = outDir.resolve("benchmark_summary_seed_" + seed + ".csv");
            try (BufferedWriter writer = Files.newBufferedWriter(csvFile)) {
                writer.write("module,algorithm,input_size,seed,wall_time_ms,p50_ms,p95_ms,op_count,quality_metric,baseline_gap_pct,validator_pass\n");
                // TODO [M1-4.2, M2-4.3, M3-4.2]: Invoke Part 1, Part 2, and Part 3 scaling benchmarks here.
            }
            new com.factorysim.part3.Part3BenchmarkSuite().appendToCsv(csvFile, seed);
            System.out.println("[BenchmarkRunner] Wrote template CSV: " + csvFile.toAbsolutePath());
        } catch (IOException e) {
            throw new RuntimeException("Failed to write benchmark CSV", e);
=======
    public Path runPart1Suite(Path outputCsv) throws IOException {
        if (outputCsv.getParent() != null) {
            Files.createDirectories(outputCsv.getParent());
>>>>>>> Stashed changes
        }
        List<String> rows = new ArrayList<>();
        rows.add(CSV_HEADER);

        // 1. Sorting scaling: Merge Sort vs Counting/Radix Sort
        int[] sortSizes = {1_000, 10_000, 50_000, 100_000};
        CargoSorter sorter = new CargoSorter();
        for (int n : sortSizes) {
            SeededGenerator gen = new SeededGenerator(seed);
            List<Crate> crates = gen.generateCrates(n, 1, 50);

            StatsCounter ms = new StatsCounter();
            long t0 = System.nanoTime();
            sorter.mergeSort(crates, ms);
            double mergeMs = (System.nanoTime() - t0) / 1_000_000.0;
            rows.add(formatRow("P1-Sort", "MergeSort", n, seed, mergeMs, mergeMs, mergeMs, ms.comparisons, 0.0, 0.0, true));

            StatsCounter rs = new StatsCounter();
            long t1 = System.nanoTime();
            sorter.countingRadixSort(crates, rs);
            double radixMs = (System.nanoTime() - t1) / 1_000_000.0;
            double gapPct = mergeMs > 0 ? ((mergeMs - radixMs) / mergeMs) * 100.0 : 0.0;
            rows.add(formatRow("P1-Sort", "CountingRadixSort", n, seed, radixMs, radixMs, radixMs, rs.comparisons, 0.0, gapPct, true));
        }

        // 2. Packing scaling: First-Fit vs Best-Fit TreeMap vs Closest Segment Tree
        int[][] packConfigs = {
                {200, 60},
                {1_000, 200},
                {5_000, 600}
        };
        Part1Validator validator = new Part1Validator();

        for (int[] cfg : packConfigs) {
            int crateCount = cfg[0];
            int shelfCount = cfg[1];
            SeededGenerator gen = new SeededGenerator(seed);
            CargoBatch batch = gen.generateCargoBatch("BENCH", "TRK-B", 1, crateCount, 12);

            double baseDist = 0.0;
            for (InboundEngineImpl.PackingMode mode : new InboundEngineImpl.PackingMode[]{
                    InboundEngineImpl.PackingMode.FIRST_FIT,
                    InboundEngineImpl.PackingMode.BEST_FIT_TREEMAP,
                    InboundEngineImpl.PackingMode.CLOSEST_SEGTREE
            }) {
                SeededGenerator wGen = new SeededGenerator(seed);
                WarehouseGrid grid = wGen.generateSyntheticWarehouse(shelfCount, 40);
                InboundEngineImpl engine = new InboundEngineImpl(grid);
                engine.setSortMode(mode == InboundEngineImpl.PackingMode.FIRST_FIT
                        ? InboundEngineImpl.SortMode.ARRIVAL_ORDER
                        : InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);
                engine.setPackingMode(mode);

                StatsCounter stats = new StatsCounter();
                long start = System.nanoTime();
                var rep = engine.receive(batch, 1, stats);
                double wallMs = (System.nanoTime() - start) / 1_000_000.0;

                boolean ok = validator.verify(grid, crateCount, rep.rejectedCount()).isValid();
                long ops = (mode == InboundEngineImpl.PackingMode.FIRST_FIT) ? stats.shelvesScanned : stats.treeQueries;
                if (mode == InboundEngineImpl.PackingMode.FIRST_FIT) {
                    baseDist = rep.weightedPickDistance();
                }
                double gapPct = baseDist > 0 ? ((baseDist - rep.weightedPickDistance()) / baseDist) * 100.0 : 0.0;
                rows.add(formatRow("P1-Pack", mode.name(), crateCount, seed, wallMs, wallMs, wallMs,
                        ops, rep.weightedPickDistance(), gapPct, ok));
            }
        }

        try (BufferedWriter writer = Files.newBufferedWriter(outputCsv, StandardCharsets.UTF_8)) {
            for (String row : rows) {
                writer.write(row);
                writer.newLine();
            }
        }
        return outputCsv;
    }

    public static double percentile(List<Double> values, double pct) {
        if (values == null || values.isEmpty()) return 0.0;
        List<Double> copy = new ArrayList<>(values);
        Collections.sort(copy);
        int idx = (int) Math.ceil((pct / 100.0) * copy.size()) - 1;
        idx = Math.max(0, Math.min(idx, copy.size() - 1));
        return copy.get(idx);
    }

    private static String formatRow(String module, String algo, int n, long seed,
                                    double wallMs, double p50, double p95,
                                    long ops, double quality, double gapPct, boolean pass) {
        return String.format("%s,%s,%d,%d,%.3f,%.3f,%.3f,%d,%.2f,%.2f,%b",
                module, algo, n, seed, wallMs, p50, p95, ops, quality, gapPct, pass);
    }
}
