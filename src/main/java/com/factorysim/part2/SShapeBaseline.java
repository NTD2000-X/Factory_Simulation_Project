package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * [M2-2.1] Classic S-Shape (Traversal) warehouse routing baseline:
 * Any horizontal aisle containing at least one pick is traversed end-to-end
 * in alternating serpentine directions (Left->Right, then Right->Left),
 * returning to the dock afterward.
 */
public class SShapeBaseline {
    public record SShapeResult(
            List<GridPos> orderedWaypoints,
            List<GridPos> fullTilePath,
            int totalWalkSteps
    ) {}

    /**
     * Orders pick tiles in classic S-Shape serpentine sequence (descending aisle row
     * from dock side, alternating L->R and R->L).
     */
    public List<GridPos> computeSShapeTour(GridPos dock, List<GridPos> pickTiles) {
        if (pickTiles == null || pickTiles.isEmpty()) {
            return Collections.emptyList();
        }

        Comparator<Integer> rowOrder = (dock != null && dock.row() >= 8)
                ? Comparator.reverseOrder()
                : Comparator.naturalOrder();
        Map<Integer, List<GridPos>> byAisle = new TreeMap<>(rowOrder);
        for (GridPos p : pickTiles) {
            byAisle.computeIfAbsent(p.row(), k -> new ArrayList<>()).add(p);
        }

        List<GridPos> ordered = new ArrayList<>(pickTiles.size());
        boolean leftToRight = true;
        for (List<GridPos> aislePicks : byAisle.values()) {
            aislePicks.sort(leftToRight
                    ? Comparator.comparingInt(GridPos::col)
                    : Comparator.comparingInt(GridPos::col).reversed());
            ordered.addAll(aislePicks);
            leftToRight = !leftToRight;
        }
        return ordered;
    }

    /**
     * Executes full grid-aware S-Shape traversal: enters each pick aisle from one
     * cross-aisle end, visits all picks in that aisle, exits at the opposite end,
     * alternates direction across aisles, and returns to the dock.
     */
    public SShapeResult evaluateSShapeTour(WarehouseGrid grid, GridPos dock, List<GridPos> pickTiles,
                                           WarehousePathfinder pathfinder, StatsCounter stats) {
        if (pickTiles == null || pickTiles.isEmpty()) {
            return new SShapeResult(List.of(dock), List.of(dock), 0);
        }

        Comparator<Integer> rowOrder = (dock.row() >= grid.getRows() / 2)
                ? Comparator.reverseOrder()
                : Comparator.naturalOrder();
        Map<Integer, List<GridPos>> byAisle = new TreeMap<>(rowOrder);
        for (GridPos p : pickTiles) {
            byAisle.computeIfAbsent(p.row(), k -> new ArrayList<>()).add(p);
        }

        List<GridPos> waypoints = new ArrayList<>();
        waypoints.add(dock);

        boolean leftToRight = true;
        for (Map.Entry<Integer, List<GridPos>> entry : byAisle.entrySet()) {
            int row = entry.getKey();
            List<GridPos> aislePicks = entry.getValue();
            GridPos leftEnd = findWalkableAisleEnd(grid, row, true);
            GridPos rightEnd = findWalkableAisleEnd(grid, row, false);

            aislePicks.sort(leftToRight
                    ? Comparator.comparingInt(GridPos::col)
                    : Comparator.comparingInt(GridPos::col).reversed());

            GridPos entryEnd = leftToRight ? leftEnd : rightEnd;
            GridPos exitEnd = leftToRight ? rightEnd : leftEnd;

            addIfDistinct(waypoints, entryEnd);
            for (GridPos pick : aislePicks) {
                addIfDistinct(waypoints, pick);
            }
            addIfDistinct(waypoints, exitEnd);

            leftToRight = !leftToRight;
        }
        addIfDistinct(waypoints, dock);

        List<GridPos> fullPath = new ArrayList<>();
        int totalSteps = 0;
        for (int i = 0; i + 1 < waypoints.size(); i++) {
            GridPos u = waypoints.get(i);
            GridPos v = waypoints.get(i + 1);
            List<GridPos> seg = pathfinder.getCachedPath(grid, u, v, stats);
            if (seg.isEmpty()) {
                return new SShapeResult(waypoints, Collections.emptyList(), Integer.MAX_VALUE);
            }
            if (fullPath.isEmpty()) {
                fullPath.addAll(seg);
            } else {
                fullPath.addAll(seg.subList(1, seg.size()));
            }
            totalSteps += (seg.size() - 1);
        }

        return new SShapeResult(
                Collections.unmodifiableList(waypoints),
                Collections.unmodifiableList(fullPath),
                totalSteps
        );
    }

    private GridPos findWalkableAisleEnd(WarehouseGrid grid, int row, boolean fromLeft) {
        if (fromLeft) {
            for (int c = 0; c < grid.getCols(); c++) {
                GridPos p = new GridPos(row, c);
                if (grid.isWalkable(p)) return p;
            }
        } else {
            for (int c = grid.getCols() - 1; c >= 0; c--) {
                GridPos p = new GridPos(row, c);
                if (grid.isWalkable(p)) return p;
            }
        }
        return null;
    }

    private void addIfDistinct(List<GridPos> list, GridPos pos) {
        if (pos == null) return;
        if (list.isEmpty() || !list.get(list.size() - 1).equals(pos)) {
            list.add(pos);
        }
    }
}
