package com.factorysim.core.metrics;

import com.factorysim.core.io.SeededGenerator;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.CargoSorter;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.Part1Validator;
import com.factorysim.part2.Part2BenchmarkSuite;
import com.factorysim.part3.Part3BenchmarkSuite;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * [M1-4.2 / M2-4.3 / M3-4.2] Unified multi-scale CSV benchmark harness exporting
 * standardized RFC-4180 CSVs for Report Section 6 (Figs 6.1 - 6.9) and Tab 4 visualization.
 */
public class BenchmarkRunner {
    private static final String CSV_HEADER =
            "module,algorithm,input_size,seed,wall_time_ms,p50_ms,p95_ms,op_count,quality_metric,baseline_gap_pct,validator_pass";

    private final long seed;

    public BenchmarkRunner(long seed) {
        this.seed = seed;
    }

    /** Executes all three modules (Part 1, Part 2, Part 3) and writes unified CSV to benchmarks/results/. */
    public void runAll() {
        runAll(false);
    }

    public Path runAll(boolean fastSmokeMode) {
        Path outDir = Path.of("benchmarks", "results");
        Path summaryCsv = outDir.resolve("benchmark_summary_seed_" + seed + ".csv");
        try {
            Files.createDirectories(outDir);
            List<String> allRows = new ArrayList<>();
            allRows.add(CSV_HEADER);

            // Part 1 rows
            allRows.addAll(runPart1Rows(fastSmokeMode));

            // Part 2 rows (also writes part2_benchmarks_seed_<seed>.csv)
            Part2BenchmarkSuite p2Suite = new Part2BenchmarkSuite(seed);
            Path p2Csv = p2Suite.runAndExport(outDir, fastSmokeMode);
            List<String> p2Lines = Files.readAllLines(p2Csv, StandardCharsets.UTF_8);
            for (int i = 1; i < p2Lines.size(); i++) {
                if (!p2Lines.get(i).isBlank()) {
                    allRows.add(p2Lines.get(i));
                }
            }

            // Part 3 rows
            Part3BenchmarkSuite p3Suite = new Part3BenchmarkSuite();
            for (Part3BenchmarkSuite.BenchmarkRow row : p3Suite.runAll(seed, fastSmokeMode)) {
                allRows.add(row.toCsvLine());
            }

            try (BufferedWriter writer = Files.newBufferedWriter(summaryCsv, StandardCharsets.UTF_8)) {
                for (String row : allRows) {
                    writer.write(row);
                    writer.newLine();
                }
            }
            System.out.println("[BenchmarkRunner] Wrote unified CSV (" + (allRows.size() - 1)
                    + " rows): " + summaryCsv.toAbsolutePath());
            return summaryCsv;
        } catch (IOException e) {
            throw new RuntimeException("Failed to write benchmark CSV", e);
        }
    }

    /** Standalone Part 1 scaling suite (used by Part1ValidatorAndBenchmarkTest & Tab 4). */
    public Path runPart1Suite(Path outputCsv) throws IOException {
        if (outputCsv.getParent() != null) {
            Files.createDirectories(outputCsv.getParent());
        }
        List<String> rows = new ArrayList<>();
        rows.add(CSV_HEADER);
        rows.addAll(runPart1Rows(false));

        try (BufferedWriter writer = Files.newBufferedWriter(outputCsv, StandardCharsets.UTF_8)) {
            for (String row : rows) {
                writer.write(row);
                writer.newLine();
            }
        }
        return outputCsv;
    }

    private List<String> runPart1Rows(boolean fastSmokeMode) {
        List<String> rows = new ArrayList<>();

        // 1. Sorting scaling: Merge Sort vs Counting/Radix Sort
        int[] sortSizes = fastSmokeMode ? new int[]{1_000, 10_000} : new int[]{1_000, 10_000, 50_000, 100_000};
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
        int[][] packConfigs = fastSmokeMode
                ? new int[][]{{200, 60}, {1_000, 200}}
                : new int[][]{{200, 60}, {1_000, 200}, {5_000, 600}};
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

                boolean ok = validator.verify(grid, engine.getInventoryIndex(), crateCount, rep.rejectedCount()).isValid();
                long ops = (mode == InboundEngineImpl.PackingMode.FIRST_FIT) ? stats.shelvesScanned : stats.treeQueries;
                if (mode == InboundEngineImpl.PackingMode.FIRST_FIT) {
                    baseDist = rep.weightedPickDistance();
                }
                double gapPct = baseDist > 0 ? ((baseDist - rep.weightedPickDistance()) / baseDist) * 100.0 : 0.0;
                rows.add(formatRow("P1-Pack", mode.name(), crateCount, seed, wallMs, wallMs, wallMs,
                        ops, rep.weightedPickDistance(), gapPct, ok));
            }
        }
        return rows;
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
        return String.format(Locale.US, "%s,%s,%d,%d,%.3f,%.3f,%.3f,%d,%.2f,%.2f,%b",
                module, algo, n, seed, wallMs, p50, p95, ops, quality, gapPct, pass);
    }
}
