package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.RouteLeg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * [M3-2.2] Exact Time-Dependent A* using admissible heuristic h(u, goal) = Euclidean(u, goal) / V_max.
 * Matches TD-Dijkstra exact arrival time while expanding significantly fewer nodes.
 */
public class TdAStarSolver {
    private record State(int nodeId, int arrivalTick, double fScore) {}

    public RouteLeg solve(CityGraph graph, FifoCostModel costModel, int fromNode, int toNode, int departTick, StatsCounter stats) {
        CityNode goal = graph.getNode(toNode);
        Map<Integer, Integer> bestArr = new HashMap<>();
        Map<Integer, Integer> parent = new HashMap<>();
        PriorityQueue<State> pq = new PriorityQueue<>(Comparator.comparingDouble(State::fScore));

        bestArr.put(fromNode, departTick);
        pq.offer(new State(fromNode, departTick, departTick + heuristic(graph.getNode(fromNode), goal, graph.getMaxSpeedMps())));

        while (!pq.isEmpty()) {
            State cur = pq.poll();
            stats.heapPops++;
            if (cur.arrivalTick() > bestArr.getOrDefault(cur.nodeId(), Integer.MAX_VALUE)) continue;
            stats.nodesExpanded++;
            if (cur.nodeId() == toNode) break;

            for (CityEdge e : graph.outgoing(cur.nodeId())) {
                if (e.isClosed()) continue;
                int nextArr = costModel.arrivalTime(e, cur.arrivalTick());
                if (nextArr < bestArr.getOrDefault(e.getTo(), Integer.MAX_VALUE)) {
                    bestArr.put(e.getTo(), nextArr);
                    parent.put(e.getTo(), cur.nodeId());
                    double h = heuristic(graph.getNode(e.getTo()), goal, graph.getMaxSpeedMps());
                    pq.offer(new State(e.getTo(), nextArr, nextArr + h));
                }
            }
        }

        if (!bestArr.containsKey(toNode)) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        List<Integer> path = new ArrayList<>();
        for (Integer cur = toNode; cur != null; cur = parent.get(cur)) {
            path.add(cur);
            if (cur == fromNode) break;
        }
        Collections.reverse(path);
        return new RouteLeg(fromNode, toNode, path, departTick, bestArr.get(toNode), 0);
    }

    private double heuristic(CityNode a, CityNode b, double maxSpeedMps) {
        if (a == null || b == null || maxSpeedMps <= 0.0) return 0.0;
        return Math.hypot(a.x() - b.x(), a.y() - b.y()) / maxSpeedMps;
    }
}
