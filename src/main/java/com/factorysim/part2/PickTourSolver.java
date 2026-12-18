package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * [M2-2.2 / M2-4.1 / M2-4.2] Multi-shelf pick tour solver:
 *  - Core (Week 2): Nearest-Neighbor O(k^2) + 2-Opt local search O(k^2)/pass
 *  - Extension (Week 4 M2-4.1): Held-Karp exact DP oracle O(k^2 * 2^k) for k <= 12 (n <= 13)
 *  - Extension (Week 4 M2-4.2): Rush-order Cheapest Insertion & Open-Chain Blocked-Aisle Replanning
 */
public class PickTourSolver {
    private static final int MAX_TWO_OPT_PASSES = 1000;
    public static final int MAX_HELD_KARP_STOPS = 14;

    public record TourPlan(
            List<StockAllocation> orderedStops,
            List<GridPos> fullTilePath,
            int nearestNeighborSteps,
            int twoOptSteps
    ) {}

    public record HeldKarpResult(
            List<Integer> optimalTour,
            int optimalDistance,
            long dpStatesEvaluated
    ) {}

    public record CheapestInsertionResult(
            int insertIndex,
            int deltaSteps
    ) {}

    /**
     * Constructs a closed tour starting & ending at index 0 (dock/start) via
     * Nearest-Neighbor heuristic, then refines it via 2-Opt edge swaps.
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
     * [M2-4.1] Exact Held-Karp Dynamic Programming oracle in O(k^2 * 2^k) time and O(k * 2^k) space.
     * Returns exact minimum closed-tour distance starting and ending at index 0.
     */
    public int solveHeldKarpExact(int[][] distMatrix, StatsCounter stats) {
        return solveHeldKarpWithTour(distMatrix, stats).optimalDistance();
    }

    /**
     * [M2-4.1] Held-Karp exact DP returning both optimal tour permutation [0, ...] and exact distance.
     */
    public HeldKarpResult solveHeldKarpWithTour(int[][] distMatrix, StatsCounter stats) {
        if (distMatrix == null || distMatrix.length == 0) {
            return new HeldKarpResult(List.of(), 0, 0L);
        }
        int n = distMatrix.length;
        if (n == 1) {
            return new HeldKarpResult(List.of(0), 0, 1L);
        }
        int k = n - 1; // shelf stops 1..k mapped to bit indices 0..k-1
        if (k > MAX_HELD_KARP_STOPS) {
            throw new IllegalArgumentException(
                    "Held-Karp exact DP supports at most " + MAX_HELD_KARP_STOPS + " stops, got " + k
            );
        }

        int maskCount = 1 << k;
        int fullMask = maskCount - 1;
        int[][] dp = new int[maskCount][k];
        int[][] parent = new int[maskCount][k];
        for (int m = 0; m < maskCount; m++) {
            Arrays.fill(dp[m], Integer.MAX_VALUE);
            Arrays.fill(parent[m], -1);
        }

        long statesEvaluated = 0L;
        for (int i = 0; i < k; i++) {
            dp[1 << i][i] = distMatrix[0][i + 1];
            statesEvaluated++;
        }

        for (int mask = 1; mask < maskCount; mask++) {
            for (int last = 0; last < k; last++) {
                int curCost = dp[mask][last];
                if (curCost == Integer.MAX_VALUE) continue;

                int remaining = fullMask ^ mask;
                for (int sub = remaining; sub != 0; sub &= (sub - 1)) {
                    int bit = sub & -sub;
                    int next = Integer.numberOfTrailingZeros(bit);
                    int step = distMatrix[last + 1][next + 1];
                    statesEvaluated++;
                    if (step == Integer.MAX_VALUE) continue;
                    int nextCost = curCost + step;
                    int nextMask = mask | bit;
                    if (nextCost < dp[nextMask][next]) {
                        dp[nextMask][next] = nextCost;
                        parent[nextMask][next] = last;
                    }
                }
            }
        }

        if (stats != null) {
            stats.dpStates += statesEvaluated;
        }

        int bestDist = Integer.MAX_VALUE;
        int bestLast = -1;
        for (int last = 0; last < k; last++) {
            int cur = dp[fullMask][last];
            int back = distMatrix[last + 1][0];
            if (cur < Integer.MAX_VALUE && back < Integer.MAX_VALUE) {
                int total = cur + back;
                if (total < bestDist) {
                    bestDist = total;
                    bestLast = last;
                }
            }
        }

        if (bestLast == -1) {
            return new HeldKarpResult(List.of(), Integer.MAX_VALUE, statesEvaluated);
        }

        List<Integer> reversedStops = new ArrayList<>(k);
        int curMask = fullMask;
        int curIdx = bestLast;
        while (curIdx != -1) {
            reversedStops.add(curIdx + 1);
            int prev = parent[curMask][curIdx];
            curMask ^= (1 << curIdx);
            curIdx = prev;
        }
        Collections.reverse(reversedStops);

        List<Integer> fullTour = new ArrayList<>(n);
        fullTour.add(0);
        fullTour.addAll(reversedStops);
        return new HeldKarpResult(Collections.unmodifiableList(fullTour), bestDist, statesEvaluated);
    }

    /** Returns optimality gap percentage: 100 * (heuristic - exact) / exact. */
    public double computeOptimalityGapPercent(int heuristicSteps, int exactSteps) {
        if (exactSteps <= 0 || exactSteps == Integer.MAX_VALUE || heuristicSteps == Integer.MAX_VALUE) {
            return 0.0;
        }
        return 100.0 * (heuristicSteps - exactSteps) / exactSteps;
    }

    /**
     * [M2-4.2] Rush-order Cheapest Insertion: evaluates inserting newTile into every position
     * of the open picker chain [currentPos -> remainingStops -> dockPos] minimizing delta distance.
     */
    public CheapestInsertionResult findCheapestInsertion(WarehouseGrid grid, GridPos currentPos, GridPos dockPos,
                                                         List<StockAllocation> remainingStops, GridPos newTile,
                                                         WarehousePathfinder pathfinder, StatsCounter stats) {
        List<GridPos> chain = new ArrayList<>(remainingStops.size() + 2);
        chain.add(currentPos);
        for (StockAllocation s : remainingStops) {
            chain.add(s.accessTile());
        }
        chain.add(dockPos);

        int bestIndex = 0;
        int bestDelta = Integer.MAX_VALUE;

        for (int i = 0; i < chain.size() - 1; i++) {
            GridPos u = chain.get(i);
            GridPos v = chain.get(i + 1);
            int dUx = pathfinder.shortestDistance(grid, u, newTile, stats);
            int dXv = pathfinder.shortestDistance(grid, newTile, v, stats);
            int dUv = pathfinder.shortestDistance(grid, u, v, stats);
            if (dUx == Integer.MAX_VALUE || dXv == Integer.MAX_VALUE) continue;
            int delta = (dUv == Integer.MAX_VALUE) ? (dUx + dXv) : (dUx + dXv - dUv);
            if (delta < bestDelta) {
                bestDelta = delta;
                bestIndex = i;
            }
        }
        return new CheapestInsertionResult(bestIndex, bestDelta);
    }

    /**
     * End-to-end closed tour planner from startPos (typically dock) -> stops -> startPos.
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

        List<GridPos> fullPath = stitchClosedPath(grid, points, twoOptTour, pathfinder, stats);
        return new TourPlan(
                Collections.unmodifiableList(orderedStops),
                fullPath,
                nnSteps,
                fullPath.isEmpty() ? Integer.MAX_VALUE : twoOptSteps
        );
    }

    /**
     * [M2-4.2] Open-chain replanner for mid-tour disruptions (blocked aisle or rush insertion):
     * Plans a legal tile path strictly from currentPos -> remainingStops (NN + open 2-Opt) -> dockPos
     * without teleporting the picker back to the dock.
     */
    public TourPlan planRemainingTourToDock(WarehouseGrid grid, GridPos currentPos, GridPos dockPos,
                                            List<StockAllocation> remainingStops,
                                            WarehousePathfinder pathfinder, StatsCounter stats) {
        if (remainingStops == null || remainingStops.isEmpty()) {
            List<GridPos> returnPath = pathfinder.getCachedPath(grid, currentPos, dockPos, stats);
            int steps = returnPath.isEmpty() ? Integer.MAX_VALUE : (returnPath.size() - 1);
            return new TourPlan(List.of(), returnPath, steps, steps);
        }

        if (currentPos.equals(dockPos)) {
            return planPickerTour(grid, dockPos, remainingStops, pathfinder, stats);
        }

        int k = remainingStops.size();
        int dockIdx = k + 1;
        List<GridPos> points = new ArrayList<>(k + 2);
        points.add(currentPos);
        for (StockAllocation s : remainingStops) {
            points.add(s.accessTile());
        }
        points.add(dockPos);

        int[][] dm = pathfinder.computeDistanceMatrix(grid, points, stats);

        // Open Nearest-Neighbor from 0 through 1..k, finishing at dockIdx
        boolean[] visited = new boolean[k + 2];
        visited[0] = true;
        visited[dockIdx] = true;
        List<Integer> chain = new ArrayList<>(k + 2);
        chain.add(0);
        int cur = 0;
        for (int step = 0; step < k; step++) {
            int bestNext = -1;
            int bestDist = Integer.MAX_VALUE;
            for (int c = 1; c <= k; c++) {
                if (visited[c]) continue;
                if (stats != null) stats.comparisons++;
                int d = dm[cur][c];
                if (d < bestDist || bestNext == -1) {
                    bestDist = d;
                    bestNext = c;
                }
            }
            if (bestNext == -1) break;
            visited[bestNext] = true;
            chain.add(bestNext);
            cur = bestNext;
        }
        chain.add(dockIdx);
        int nnSteps = openChainDistance(chain, dm);

        // Open 2-Opt over interior stop indices [1..k]
        boolean improved = true;
        int pass = 0;
        while (improved && pass < MAX_TWO_OPT_PASSES) {
            improved = false;
            pass++;
            for (int i = 1; i < k; i++) {
                int a = chain.get(i - 1);
                int b = chain.get(i);
                for (int j = i + 1; j <= k; j++) {
                    int c = chain.get(j);
                    int d = chain.get(j + 1);
                    if (stats != null) stats.comparisons++;
                    if (safeAdd(dm[a][c], dm[b][d]) < safeAdd(dm[a][b], dm[c][d])) {
                        reverseSublist(chain, i, j);
                        b = chain.get(i);
                        improved = true;
                    }
                }
            }
        }
        int twoOptSteps = openChainDistance(chain, dm);

        List<StockAllocation> orderedStops = new ArrayList<>(k);
        for (int i = 1; i <= k; i++) {
            orderedStops.add(remainingStops.get(chain.get(i) - 1));
        }

        List<GridPos> fullPath = new ArrayList<>();
        for (int i = 0; i + 1 < chain.size(); i++) {
            List<GridPos> seg = pathfinder.getCachedPath(grid, points.get(chain.get(i)), points.get(chain.get(i + 1)), stats);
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

    /** Rebuilds the exact tile-by-tile path preserving an explicit stop order (used after Cheapest Insertion). */
    public TourPlan buildFixedOrderPlanToDock(WarehouseGrid grid, GridPos currentPos, GridPos dockPos,
                                              List<StockAllocation> fixedStops,
                                              WarehousePathfinder pathfinder, StatsCounter stats) {
        List<GridPos> waypoints = new ArrayList<>(fixedStops.size() + 2);
        waypoints.add(currentPos);
        for (StockAllocation s : fixedStops) {
            waypoints.add(s.accessTile());
        }
        waypoints.add(dockPos);

        List<GridPos> fullPath = new ArrayList<>();
        int totalSteps = 0;
        for (int i = 0; i + 1 < waypoints.size(); i++) {
            List<GridPos> seg = pathfinder.getCachedPath(grid, waypoints.get(i), waypoints.get(i + 1), stats);
            if (seg.isEmpty()) {
                return new TourPlan(List.copyOf(fixedStops), Collections.emptyList(), Integer.MAX_VALUE, Integer.MAX_VALUE);
            }
            if (fullPath.isEmpty()) {
                fullPath.addAll(seg);
            } else {
                fullPath.addAll(seg.subList(1, seg.size()));
            }
            totalSteps += (seg.size() - 1);
        }
        return new TourPlan(List.copyOf(fixedStops), Collections.unmodifiableList(fullPath), totalSteps, totalSteps);
    }

    private List<GridPos> stitchClosedPath(WarehouseGrid grid, List<GridPos> points, List<Integer> tour,
                                           WarehousePathfinder pathfinder, StatsCounter stats) {
        List<GridPos> fullPath = new ArrayList<>();
        for (int i = 0; i < tour.size(); i++) {
            GridPos from = points.get(tour.get(i));
            GridPos to = points.get(tour.get((i + 1) % tour.size()));
            List<GridPos> seg = pathfinder.getCachedPath(grid, from, to, stats);
            if (seg.isEmpty()) {
                return Collections.emptyList();
            }
            if (fullPath.isEmpty()) {
                fullPath.addAll(seg);
            } else {
                fullPath.addAll(seg.subList(1, seg.size()));
            }
        }
        return Collections.unmodifiableList(fullPath);
    }

    private int openChainDistance(List<Integer> chain, int[][] dm) {
        long total = 0L;
        for (int i = 0; i + 1 < chain.size(); i++) {
            int d = dm[chain.get(i)][chain.get(i + 1)];
            if (d == Integer.MAX_VALUE) return Integer.MAX_VALUE;
            total += d;
        }
        return (int) Math.min(Integer.MAX_VALUE, total);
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
