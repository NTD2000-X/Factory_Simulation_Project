package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.RouteLeg;

import java.util.List;

/** [M3-2.1] Free-flow Static Dijkstra baseline (ignores live traffic and tram schedules). */
public class StaticDijkstraBaseline {
    public RouteLeg planStaticRoute(CityGraph graph, int fromNode, int toNode, int departTick, StatsCounter stats) {
        // TODO [M3-2.1]: Implement plain Dijkstra on edge.baseTravelTicks()
        return new RouteLeg(fromNode, toNode, List.of(fromNode, toNode), departTick, departTick + 1, 0);
    }
}
