package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.WarehouseGrid;

import java.util.Collections;
import java.util.List;

/** [M2-2.1] Warehouse aisle A* (Manhattan heuristic) + pairwise distance matrix cache. */
public class WarehousePathfinder {
    public List<GridPos> findShortestPath(WarehouseGrid grid, GridPos start, GridPos goal, StatsCounter stats) {
        // TODO [M2-2.1]: Implement A* with Manhattan heuristic h(a,b)=|dr|+|dc| counting stats.nodesExpanded
        return Collections.singletonList(goal);
    }
}
