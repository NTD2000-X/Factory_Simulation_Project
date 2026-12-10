package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * [M2-2.2 / M2-4.1] Multi-shelf pick tour solver:
 *  - Core (Week 2): Nearest-Neighbor construction O(k^2) + 2-Opt local search O(k^2)/pass
 *  - Extension (Week 4): Held-Karp exact DP oracle O(k^2 * 2^k) for k <= 12
 */
public class PickTourSolver {
    private static final int MAX_TWO_OPT_PASSES = 1000;

    public record TourPlan(
            List<StockAllocation> orderedStops,
            List<GridPos> fullTilePath,
            int nearestNeighborSteps,
            int twoOptSteps
    ) {}

    /**
     * Constructs a closed tour starting & ending at index 0 (dock/start) via
     * Nearest-Neighbor heuristic, then refines it via 2-Opt edge swaps.
     *
     * @param distMatrix Symmetric (m x m) shortest-distance matrix where index 0 is the start/dock.
     * @return Permutation of [0, s1, ..., sk] representing closed tour 0 -> s1 -> ... -> sk -> 0.
     */
    public List<Integer> solveNearestNeighborAndTwoOpt(int[][] distMatrix, StatsCounter stats) {
        List<Integer> nnTour = solveNearestNeighbor(distMatrix, stats);
        return improveWithTwoOpt(nnTour, distMatrix, stats);
    }

    /** Nearest-Neighbor construction starting at index 0 in O(k^2). */
    public List<Integer> solveNearestNeighbor(int[][] distMatrix, StatsCounter stats) {
        if (distMatrix == null || distMatrix.length == 0) {
            return Collections.emptyList();
        }
        int n = distMatrix.length;
        boolean[] visited = new boolean[n];
        List<Integer> tour = new ArrayList<>(n);

        int current = 0;
        visited[0] = true;
        tour.add(0);

        for (int step = 1; step < n; step++) {
            int bestNext = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int candidate = 1; candidate < n; candidate++) {
                if (visited[candidate]) continue;
                if (stats != null) stats.comparisons++;
                int d = distMatrix[current][candidate];
                if (d < bestDist || bestNext == -1) {
                    bestDist = d;
                    bestNext = candidate;
                }
            }
            if (bestNext == -1) break;
            visited[bestNext] = true;
            tour.add(bestNext);
            current = bestNext;
        }
        return tour;
    }

    /**
     * 2-Opt local search over a closed tour starting & ending at index 0.
     * Repeatedly reverses sub-segments [i..j] (1 <= i < j <= n-1) whenever
     * d(a, c) + d(b, d) < d(a, b) + d(c, d).
     * Guaranteed: tourDistance(output) <= tourDistance(initialTour) on symmetric matrices.
     */
    public List<Integer> improveWithTwoOpt(List<Integer> initialTour, int[][] distMatrix, StatsCounter stats) {
        if (initialTour == null || initialTour.size() < 4) {
            return initialTour == null ? Collections.emptyList() : new ArrayList<>(initialTour);
        }

        List<Integer> tour = new ArrayList<>(initialTour);
        int n = tour.size();
        boolean improved = true;
        int pass = 0;

        while (improved && pass < MAX_TWO_OPT_PASSES) {
            improved = false;
            pass++;

            for (int i = 1; i < n - 1; i++) {
                int a = tour.get(i - 1);
                int b = tour.get(i);
                for (int j = i + 1; j < n; j++) {
                    int c = tour.get(j);
                    int d = (j + 1 < n) ? tour.get(j + 1) : tour.get(0);

                    if (stats != null) stats.comparisons++;
                    long oldEdgeCost = safeAdd(distMatrix[a][b], distMatrix[c][d]);
                    long newEdgeCost = safeAdd(distMatrix[a][c], distMatrix[b][d]);

                    if (newEdgeCost < oldEdgeCost) {
                        reverseSublist(tour, i, j);
                        b = tour.get(i);
                        improved = true;
                    }
                }
            }
        }
        return tour;
    }

    /** Computes exact closed tour distance: tour[0] -> tour[1] -> ... -> tour[n-1] -> tour[0]. */
    public int tourDistance(List<Integer> tour, int[][] distMatrix) {
        if (tour == null || tour.size() <= 1) {
            return 0;
        }
        long total = 0L;
        int n = tour.size();
        for (int i = 0; i < n; i++) {
            int u = tour.get(i);
            int v = tour.get((i + 1) % n);
            int d = distMatrix[u][v];
            if (d == Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
            total += d;
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
    }

    /**
     * End-to-end picker tour planner: computes A* pairwise distance matrix over
     * [startPos, stop_1..stop_k], solves NN + 2-Opt, and stitches the full legal
     * tile-by-tile path returning to startPos (dock).
     */
    public TourPlan planPickerTour(WarehouseGrid grid, GridPos startPos, List<StockAllocation> stops,
                                   WarehousePathfinder pathfinder, StatsCounter stats) {
        if (stops == null || stops.isEmpty()) {
            return new TourPlan(List.of(), List.of(startPos), 0, 0);
        }

        List<GridPos> points = new ArrayList<>(stops.size() + 1);
        points.add(startPos);
        for (StockAllocation s : stops) {
            points.add(s.accessTile());
        }

        int[][] distMatrix = pathfinder.computeDistanceMatrix(grid, points, stats);
        List<Integer> nnTour = solveNearestNeighbor(distMatrix, stats);
        int nnSteps = tourDistance(nnTour, distMatrix);

        List<Integer> twoOptTour = improveWithTwoOpt(nnTour, distMatrix, stats);
        int twoOptSteps = tourDistance(twoOptTour, distMatrix);

        List<StockAllocation> orderedStops = new ArrayList<>(stops.size());
        for (int idx : twoOptTour) {
            if (idx > 0) {
                orderedStops.add(stops.get(idx - 1));
            }
        }

        List<GridPos> fullPath = new ArrayList<>();
        for (int i = 0; i < twoOptTour.size(); i++) {
            GridPos from = points.get(twoOptTour.get(i));
            GridPos to = points.get(twoOptTour.get((i + 1) % twoOptTour.size()));
            List<GridPos> seg = pathfinder.getCachedPath(grid, from, to, stats);
            if (seg.isEmpty()) {
                return new TourPlan(orderedStops, Collections.emptyList(), nnSteps, Integer.MAX_VALUE);
            }
            if (fullPath.isEmpty()) {
                fullPath.addAll(seg);
            } else {
                fullPath.addAll(seg.subList(1, seg.size()));
            }
        }

        return new TourPlan(
                Collections.unmodifiableList(orderedStops),
                Collections.unmodifiableList(fullPath),
                nnSteps,
                twoOptSteps
        );
    }

    public int solveHeldKarpExact(int[][] distMatrix, StatsCounter stats) {
        // TODO [M2-4.1]: Extension (Week 4) — Implement O(k^2 * 2^k) Held-Karp exact DP oracle for k <= 12
        return 0;
    }

    private void reverseSublist(List<Integer> list, int left, int right) {
        while (left < right) {
            Collections.swap(list, left, right);
            left++;
            right--;
        }
    }

    private long safeAdd(int a, int b) {
        if (a == Integer.MAX_VALUE || b == Integer.MAX_VALUE) {
            return Long.MAX_VALUE / 4;
        }
        return (long) a + (long) b;
    }
}
