package com.factorysim.core.metrics;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Automated seeded benchmark runner exporting standardized CSV rows to benchmarks/results/.
 * Owned by Member 1 (shared harness); each member adds their benchmark suite in Week 4.
 */
public class BenchmarkRunner {
    private final long seed;

    public BenchmarkRunner(long seed) {
        this.seed = seed;
    }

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
        }
    }
}
