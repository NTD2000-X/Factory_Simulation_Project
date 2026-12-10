package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * [M2-2.1] Warehouse aisle pathfinder:
 *  - A* Search with admissible Manhattan heuristic h(a, b) = |dr| + |dc|
 *  - Exact BFS reference solver for correctness & node-expansion comparison
 *  - Symmetric pairwise distance & path cache with explicit invalidation on aisle block
 */
public class WarehousePathfinder {
    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private record NodeState(GridPos pos, int gScore, int fScore, int hScore) {}
    private record PairKey(GridPos a, GridPos b) {
        static PairKey canonical(GridPos p1, GridPos p2) {
            int cmp = Integer.compare(p1.row(), p2.row());
            if (cmp == 0) cmp = Integer.compare(p1.col(), p2.col());
            return (cmp <= 0) ? new PairKey(p1, p2) : new PairKey(p2, p1);
        }
    }

    private final Map<PairKey, Integer> distanceCache = new HashMap<>();
    private final Map<PairKey, List<GridPos>> pathCache = new HashMap<>();
    private int cachedBlockedSignature = -1;

    /** Clears cached distances/paths (call whenever an aisle is blocked or unblocked). */
    public void invalidateCache() {
        distanceCache.clear();
        pathCache.clear();
        cachedBlockedSignature = -1;
    }

    private void syncCacheWithGrid(WarehouseGrid grid) {
        int sig = grid.getBlockedCells().hashCode() * 31 + grid.getBlockedCells().size();
        if (sig != cachedBlockedSignature) {
            distanceCache.clear();
            pathCache.clear();
            cachedBlockedSignature = sig;
        }
    }

    /**
     * Exact A* shortest path on the 4-connected walkable warehouse grid using
     * admissible & consistent Manhattan heuristic.
     *
     * @return Full tile sequence [start, ..., goal], or empty list if unreachable.
     */
    public List<GridPos> findShortestPath(WarehouseGrid grid, GridPos start, GridPos goal, StatsCounter stats) {
        if (grid == null || start == null || goal == null) {
            return Collections.emptyList();
        }
        if (!grid.isWalkable(start) || !grid.isWalkable(goal)) {
            return Collections.emptyList();
        }
        if (start.equals(goal)) {
            return List.of(start);
        }

        long t0 = System.nanoTime();
        Map<GridPos, Integer> bestG = new HashMap<>();
        Map<GridPos, GridPos> parent = new HashMap<>();

        PriorityQueue<NodeState> open = new PriorityQueue<>(
                Comparator.comparingInt(NodeState::fScore)
                        .thenComparingInt(NodeState::hScore)
                        .thenComparingInt(s -> s.pos().row())
                        .thenComparingInt(s -> s.pos().col())
        );

        int h0 = start.manhattanTo(goal);
        bestG.put(start, 0);
        open.offer(new NodeState(start, 0, h0, h0));

        boolean found = false;
        while (!open.isEmpty()) {
            NodeState cur = open.poll();
            if (stats != null) stats.heapPops++;

            int knownG = bestG.getOrDefault(cur.pos(), Integer.MAX_VALUE);
            if (cur.gScore() > knownG) {
                continue;
            }
            if (stats != null) stats.nodesExpanded++;

            if (cur.pos().equals(goal)) {
                found = true;
                break;
            }

            for (int[] d : DIRS) {
                GridPos next = new GridPos(cur.pos().row() + d[0], cur.pos().col() + d[1]);
                if (!grid.isWalkable(next)) {
                    continue;
                }
                int tentativeG = cur.gScore() + 1;
                if (tentativeG < bestG.getOrDefault(next, Integer.MAX_VALUE)) {
                    bestG.put(next, tentativeG);
                    parent.put(next, cur.pos());
                    int h = next.manhattanTo(goal);
                    open.offer(new NodeState(next, tentativeG, tentativeG + h, h));
                }
            }
        }

        if (stats != null) {
            stats.recordLatencyMs((System.nanoTime() - t0) / 1_000_000.0);
        }

        if (!found) {
            return Collections.emptyList();
        }
        return reconstructPath(parent, start, goal);
    }

    /**
     * Exact unweighted BFS reference solver for verifying A* optimality and measuring
     * node-expansion reduction (M2-2.1 DoD).
     */
    public List<GridPos> findShortestPathBfs(WarehouseGrid grid, GridPos start, GridPos goal, StatsCounter stats) {
        if (grid == null || start == null || goal == null) {
            return Collections.emptyList();
        }
        if (!grid.isWalkable(start) || !grid.isWalkable(goal)) {
            return Collections.emptyList();
        }
        if (start.equals(goal)) {
            return List.of(start);
        }

        Map<GridPos, GridPos> parent = new HashMap<>();
        Deque<GridPos> queue = new ArrayDeque<>();
        parent.put(start, start);
        queue.offer(start);

        boolean found = false;
        while (!queue.isEmpty()) {
            GridPos cur = queue.poll();
            if (stats != null) stats.nodesExpanded++;
            if (cur.equals(goal)) {
                found = true;
                break;
            }
            for (int[] d : DIRS) {
                GridPos next = new GridPos(cur.row() + d[0], cur.col() + d[1]);
                if (grid.isWalkable(next) && !parent.containsKey(next)) {
                    parent.put(next, cur);
                    queue.offer(next);
                }
            }
        }

        if (!found) {
            return Collections.emptyList();
        }
        return reconstructPath(parent, start, goal);
    }

    /** Returns cached A* shortest path (using undirected grid symmetry). */
    public List<GridPos> getCachedPath(WarehouseGrid grid, GridPos start, GridPos goal, StatsCounter stats) {
        if (start.equals(goal)) {
            return grid.isWalkable(start) ? List.of(start) : Collections.emptyList();
        }
        syncCacheWithGrid(grid);
        PairKey key = PairKey.canonical(start, goal);
        List<GridPos> cached = pathCache.get(key);
        if (cached != null) {
            if (stats != null) stats.cacheHits++;
            if (cached.isEmpty() || cached.get(0).equals(start)) {
                return cached;
            }
            List<GridPos> reversed = new ArrayList<>(cached);
            Collections.reverse(reversed);
            return Collections.unmodifiableList(reversed);
        }

        if (stats != null) stats.cacheMisses++;
        List<GridPos> computed = findShortestPath(grid, start, goal, stats);
        List<GridPos> toStore = computed;
        if (!computed.isEmpty() && !computed.get(0).equals(key.a())) {
            List<GridPos> rev = new ArrayList<>(computed);
            Collections.reverse(rev);
            toStore = Collections.unmodifiableList(rev);
        }
        pathCache.put(key, toStore);
        distanceCache.put(key, computed.isEmpty() ? Integer.MAX_VALUE : computed.size() - 1);
        return computed;
    }

    /** Returns exact shortest walking steps between start and goal (Integer.MAX_VALUE if unreachable). */
    public int shortestDistance(WarehouseGrid grid, GridPos start, GridPos goal, StatsCounter stats) {
        if (start.equals(goal)) {
            return grid.isWalkable(start) ? 0 : Integer.MAX_VALUE;
        }
        syncCacheWithGrid(grid);
        PairKey key = PairKey.canonical(start, goal);
        Integer cached = distanceCache.get(key);
        if (cached != null) {
            if (stats != null) stats.cacheHits++;
            return cached;
        }
        List<GridPos> path = getCachedPath(grid, start, goal, stats);
        return path.isEmpty() ? Integer.MAX_VALUE : path.size() - 1;
    }

    /**
     * Precomputes the symmetric (m x m) pairwise shortest-distance matrix over points
     * (typically [dock, stop_1, ..., stop_k]) using cached A* queries.
     */
    public int[][] computeDistanceMatrix(WarehouseGrid grid, List<GridPos> points, StatsCounter stats) {
        int m = points.size();
        int[][] matrix = new int[m][m];
        for (int i = 0; i < m; i++) {
            matrix[i][i] = 0;
            for (int j = i + 1; j < m; j++) {
                int dist = shortestDistance(grid, points.get(i), points.get(j), stats);
                matrix[i][j] = dist;
                matrix[j][i] = dist;
            }
        }
        return matrix;
    }

    public int getCacheSize() {
        return distanceCache.size();
    }

    private List<GridPos> reconstructPath(Map<GridPos, GridPos> parent, GridPos start, GridPos goal) {
        List<GridPos> path = new ArrayList<>();
        GridPos cur = goal;
        while (cur != null) {
            path.add(cur);
            if (cur.equals(start)) break;
            GridPos prev = parent.get(cur);
            if (prev == null || prev.equals(cur)) break;
            cur = prev;
        }
        Collections.reverse(path);
        return Collections.unmodifiableList(path);
    }
}
