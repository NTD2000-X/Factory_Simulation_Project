package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import java.util.Set;

/**
 * [M2-4.3] Automated seeded multi-scale benchmark suite for Part 2 (Member 2).
 * Exports standardized CSV rows to benchmarks/results/part2_benchmarks_seed_<seed>.csv
 * for Report Section 6 (Figs 6.4, 6.5, 6.6):
 *  - Held-Karp exact DP vs. A*+NN+2-Opt vs. NN vs. S-Shape across k = 4..12
 *  - Warehouse scaling across S = 100, 500, 2000 shelves (Zone Batch + 2-Opt vs Round-Robin + S-Shape)
 *  - Trip Building: 1D & 2D Dual-Capacity Knapsack DP vs. Greedy
 *  - LIFO Stack Loading vs. Order-ID Baseline rehandles
 */
public class Part2BenchmarkSuite {
    private static final String CSV_HEADER =
            "module,algorithm,input_size,seed,wall_time_ms,p50_ms,p95_ms,op_count,quality_metric,baseline_gap_pct,validator_pass";

    private final long seed;

    public Part2BenchmarkSuite(long seed) {
        this.seed = seed;
    }

    /** Generates a realistic walkable multi-aisle warehouse grid with at least targetShelves shelves. */
    public static WarehouseGrid generateSyntheticWarehouse(int targetShelves) {
        int shelvesPerRow = Math.max(10, (int) Math.ceil(Math.sqrt(targetShelves * 2.0)));
        int shelfRowsCount = Math.max(4, (int) Math.ceil((double) targetShelves / shelvesPerRow));
        int cols = shelvesPerRow + 4; // left cross-aisle + walls + right cross-aisle
        int rows = shelfRowsCount * 2 + 4;
        GridPos dock = new GridPos(rows - 2, cols / 2);

        Set<GridPos> walls = new HashSet<>();
        for (int c = 0; c < cols; c++) {
            walls.add(new GridPos(0, c));
            walls.add(new GridPos(rows - 1, c));
        }
        for (int r = 1; r < rows - 1; r++) {
            walls.add(new GridPos(r, 0));
            walls.add(new GridPos(r, cols - 1));
        }

        List<ShelfSlot> shelves = new ArrayList<>(targetShelves);
        int id = 1;
        for (int sr = 0; sr < shelfRowsCount && shelves.size() < targetShelves; sr++) {
            int row = 2 + sr * 2;
            for (int sc = 0; sc < shelvesPerRow && shelves.size() < targetShelves; sc++) {
                int col = 2 + sc;
                if (col == cols / 2) continue; // central cross-aisle for realistic shortcuts
                GridPos pos = new GridPos(row, col);
                GridPos access = new GridPos(row + 1, col);
                shelves.add(new ShelfSlot(String.format("S-%04d", id++), pos, access, (sr + sc) % 4, 20));
            }
        }
        return new WarehouseGrid(rows, cols, dock, walls, shelves);
    }

    public Path runAndExport(Path outputDir, boolean fastSmokeMode) {
        try {
            Files.createDirectories(outputDir);
            Path csvPath = outputDir.resolve("part2_benchmarks_seed_" + seed + ".csv");
            List<String> rows = new ArrayList<>();
            rows.add(CSV_HEADER);

            runHeldKarpGapBenchmarks(rows, fastSmokeMode ? new int[]{4, 6, 8} : new int[]{4, 6, 8, 10, 12});
            runWarehouseScalingBenchmarks(rows, fastSmokeMode ? new int[]{100, 300} : new int[]{100, 500, 2000});
            runKnapsackBenchmarks(rows, fastSmokeMode ? new int[]{15, 40} : new int[]{10, 30, 60, 120});
            runLifoBenchmarks(rows, fastSmokeMode ? new int[]{5, 10} : new int[]{4, 8, 12, 20});

            try (BufferedWriter writer = Files.newBufferedWriter(csvPath)) {
                for (String line : rows) {
                    writer.write(line);
                    writer.newLine();
                }
            }
            return csvPath;
        } catch (IOException e) {
            throw new RuntimeException("Failed to export Part 2 benchmarks", e);
        }
    }

    private void runHeldKarpGapBenchmarks(List<String> rows, int[] batchSizes) {
        WarehouseGrid grid = generateSyntheticWarehouse(120);
        WarehousePathfinder pf = new WarehousePathfinder();
        PickTourSolver solver = new PickTourSolver();
        SShapeBaseline sShape = new SShapeBaseline();
        Random rng = new Random(seed + 101L);

        for (int k : batchSizes) {
            List<ShelfSlot> shuffled = new ArrayList<>(grid.getShelves());
            Collections.shuffle(shuffled, rng);
            List<GridPos> points = new ArrayList<>(k + 1);
            points.add(grid.getDockPos());
            List<GridPos> pickTiles = new ArrayList<>(k);
            for (int i = 0; i < k; i++) {
                GridPos tile = shuffled.get(i).getAccessTile();
                points.add(tile);
                pickTiles.add(tile);
            }

            StatsCounter dmStats = new StatsCounter();
            int[][] dm = pf.computeDistanceMatrix(grid, points, dmStats);

            // Exact Held-Karp DP
            StatsCounter hkStats = new StatsCounter();
            long t0 = System.nanoTime();
            PickTourSolver.HeldKarpResult hk = solver.solveHeldKarpWithTour(dm, hkStats);
            double hkMs = (System.nanoTime() - t0) / 1_000_000.0;

            // Proposed NN + 2-Opt
            StatsCounter twoOptStats = new StatsCounter();
            long t1 = System.nanoTime();
            List<Integer> twoOptTour = solver.solveNearestNeighborAndTwoOpt(dm, twoOptStats);
            int twoOptDist = solver.tourDistance(twoOptTour, dm);
            double twoOptMs = (System.nanoTime() - t1) / 1_000_000.0;

            // S-Shape Baseline
            StatsCounter ssStats = new StatsCounter();
            long t2 = System.nanoTime();
            int ssDist = sShape.evaluateSShapeTour(grid, grid.getDockPos(), pickTiles, pf, ssStats).totalWalkSteps();
            double ssMs = (System.nanoTime() - t2) / 1_000_000.0;

            boolean valid = hk.optimalDistance() <= twoOptDist;
            double gapVsExact = solver.computeOptimalityGapPercent(twoOptDist, hk.optimalDistance());
            double gainVsSShape = (ssDist > 0) ? (100.0 * (ssDist - twoOptDist) / ssDist) : 0.0;

            rows.add(formatRow("part2_tour", "HeldKarp_Exact", k, hkMs, hkMs, hkMs, hk.dpStatesEvaluated(), hk.optimalDistance(), 0.0, valid));
            rows.add(formatRow("part2_tour", "AStar_NN_2Opt", k, twoOptMs, twoOptMs, twoOptMs, twoOptStats.comparisons, twoOptDist, gapVsExact, valid));
            rows.add(formatRow("part2_tour", "SShape_Baseline", k, ssMs, ssMs, ssMs, ssStats.nodesExpanded, ssDist, -gainVsSShape, valid));
        }
    }

    private void runWarehouseScalingBenchmarks(List<String> rows, int[] shelfCounts) {
        PickerAssigner assigner = new PickerAssigner();
        PickTourSolver solver = new PickTourSolver();
        SShapeBaseline sShape = new SShapeBaseline();
        Random rng = new Random(seed + 202L);

        for (int sCount : shelfCounts) {
            WarehouseGrid grid = generateSyntheticWarehouse(sCount);
            WarehousePathfinder pf = new WarehousePathfinder();
            int numPickers = (sCount >= 1000) ? 5 : (sCount >= 500 ? 3 : 2);
            int picksPerPicker = 6;
            int totalPicks = numPickers * picksPerPicker;

            List<ShelfSlot> shuffled = new ArrayList<>(grid.getShelves());
            Collections.shuffle(shuffled, rng);
            List<StockAllocation> picks = new ArrayList<>(totalPicks);
            for (int i = 0; i < totalPicks; i++) {
                ShelfSlot slot = shuffled.get(i % shuffled.size());
                picks.add(new StockAllocation(slot.getSlotId(), slot.getAccessTile(), "SKU-" + (i % 12), "BM-C" + sCount + "-" + i, 1, 500));
            }

            // Proposed: Zone Batching + A* + 2-Opt
            List<Picker> propPickers = new ArrayList<>();
            for (int i = 1; i <= numPickers; i++) propPickers.add(new Picker("P" + i, grid.getDockPos(), picksPerPicker));
            StatsCounter propStats = new StatsCounter();
            long t0 = System.nanoTime();
            assigner.assignZoneBatchedLeastLoaded(propPickers, picks, grid);
            int propWalk = 0;
            for (Picker p : propPickers) {
                propWalk += solver.planPickerTour(grid, grid.getDockPos(), p.getRemainingStops(), pf, propStats).twoOptSteps();
            }
            double propMs = (System.nanoTime() - t0) / 1_000_000.0;

            // Baseline: Round-Robin + S-Shape
            List<Picker> basePickers = new ArrayList<>();
            for (int i = 1; i <= numPickers; i++) basePickers.add(new Picker("P" + i, grid.getDockPos(), picksPerPicker));
            StatsCounter baseStats = new StatsCounter();
            long t1 = System.nanoTime();
            assigner.assignRoundRobinFifo(basePickers, picks);
            int baseWalk = 0;
            for (Picker p : basePickers) {
                List<GridPos> tiles = p.getRemainingStops().stream().map(StockAllocation::accessTile).toList();
                baseWalk += sShape.evaluateSShapeTour(grid, grid.getDockPos(), tiles, pf, baseStats).totalWalkSteps();
            }
            double baseMs = (System.nanoTime() - t1) / 1_000_000.0;

            double savingsPct = (baseWalk > 0) ? (100.0 * (baseWalk - propWalk) / baseWalk) : 0.0;
            rows.add(formatRow("part2_scale", "ZoneBatch_AStar_2Opt", sCount, propMs, propStats.percentileMs(50), propStats.percentileMs(95), propStats.nodesExpanded, propWalk, savingsPct, propWalk <= baseWalk));
            rows.add(formatRow("part2_scale", "RoundRobin_SShape", sCount, baseMs, baseStats.percentileMs(50), baseStats.percentileMs(95), baseStats.nodesExpanded, baseWalk, 0.0, true));
        }
    }

    private void runKnapsackBenchmarks(List<String> rows, int[] orderCounts) {
        TripBuilder tb = new TripBuilder();
        Random rng = new Random(seed + 303L);
        int weightCap = 35;
        int volumeCap = 28;

        for (int n : orderCounts) {
            List<Order> candidates = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                int w = 2 + rng.nextInt(10);
                int v = 2 + rng.nextInt(8);
                double prio = 15.0 + rng.nextInt(86);
                candidates.add(new Order("K-" + n + "-" + i, 1, 120, i + 1, prio, w, v, List.of(new OrderLine("SKU-A01", 1))));
            }

            StatsCounter dpStats = new StatsCounter();
            long t0 = System.nanoTime();
            List<Order> dpSel = tb.selectOrdersDualCapacityKnapsackDp(candidates, weightCap, volumeCap, dpStats);
            double dpMs = (System.nanoTime() - t0) / 1_000_000.0;
            double dpVal = dpSel.stream().mapToDouble(Order::getPriorityValue).sum();

            long t1 = System.nanoTime();
            List<Order> grSel = tb.selectOrdersDualCapacityGreedyBaseline(candidates, weightCap, volumeCap);
            double grMs = (System.nanoTime() - t1) / 1_000_000.0;
            double grVal = grSel.stream().mapToDouble(Order::getPriorityValue).sum();

            double gainPct = (grVal > 0) ? (100.0 * (dpVal - grVal) / grVal) : 0.0;
            boolean valid = dpVal + 1e-6 >= grVal;
            rows.add(formatRow("part2_knapsack", "DualCap_Knapsack_DP", n, dpMs, dpMs, dpMs, dpStats.dpStates, dpVal, gainPct, valid));
            rows.add(formatRow("part2_knapsack", "DualCap_Greedy", n, grMs, grMs, grMs, n, grVal, 0.0, true));
        }
    }

    private void runLifoBenchmarks(List<String> rows, int[] stopCounts) {
        LifoCarLoader loader = new LifoCarLoader();
        Random rng = new Random(seed + 404L);

        for (int m : stopCounts) {
            List<Order> routeSeq = new ArrayList<>(m);
            for (int i = 1; i <= m; i++) {
                routeSeq.add(new Order(String.format("ORD-%03d", i), 1, 100, i, 50.0, 3, 2, List.of()));
            }
            Collections.shuffle(routeSeq, rng);

            StatsCounter stats = new StatsCounter();
            long t0 = System.nanoTime();
            LifoCarLoader.LoadingComparison cmp = loader.compareProposedVsBaseline(routeSeq, stats);
            double ms = (System.nanoTime() - t0) / 1_000_000.0;

            rows.add(formatRow("part2_lifo", "LIFO_Reverse_Stack", m, ms, ms, ms, m, cmp.proposedRehandles(), 100.0, cmp.proposedRehandles() == 0));
            rows.add(formatRow("part2_lifo", "OrderID_Baseline", m, ms, ms, ms, cmp.baselineRehandles(), cmp.baselineRehandles(), 0.0, true));
        }
    }

    private String formatRow(String module, String algo, int size, double wallMs, double p50, double p95,
                             long ops, double quality, double gapPct, boolean pass) {
        return String.format(Locale.US, "%s,%s,%d,%d,%.4f,%.4f,%.4f,%d,%.2f,%.2f,%b",
                module, algo, size, seed, wallMs, p50, p95, ops, quality, gapPct, pass);
    }
}
