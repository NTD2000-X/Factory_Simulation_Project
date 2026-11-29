package com.factorysim.part1;

import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** [M1-2.2] Computes exact shortest walking distance from dispatch dock to all shelf access tiles via BFS. */
public class DockDistanceMap {
    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    private final Map<GridPos, Integer> distances = new HashMap<>();

    public void recompute(WarehouseGrid grid) {
        distances.clear();
        Deque<GridPos> queue = new ArrayDeque<>();
        GridPos start = grid.getDockPos();
        distances.put(start, 0);
        queue.offer(start);

        while (!queue.isEmpty()) {
            GridPos cur = queue.poll();
            int d = distances.get(cur);
            for (int[] dir : DIRS) {
                GridPos next = new GridPos(cur.row() + dir[0], cur.col() + dir[1]);
                if (grid.isWalkable(next) && !distances.containsKey(next)) {
                    distances.put(next, d + 1);
                    queue.offer(next);
                }
            }
        }

        for (ShelfSlot slot : grid.getShelves()) {
            slot.setDistanceToDock(distances.getOrDefault(slot.getAccessTile(), Integer.MAX_VALUE));
        }
    }

    public int distanceOf(GridPos pos) {
        return distances.getOrDefault(pos, Integer.MAX_VALUE);
    }
}
