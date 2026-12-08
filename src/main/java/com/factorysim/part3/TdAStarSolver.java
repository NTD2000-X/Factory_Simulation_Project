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
import java.util.Set;

/**
 * [M3-2.2] Exact Time-Dependent A* using admissible heuristic h(u, goal) = Euclidean(u, goal) / V_max.
 * Matches TD-Dijkstra exact arrival time while expanding significantly fewer nodes.
 */
public class TdAStarSolver {
    private record State(int nodeId, int arrivalTick, double fScore) {}

    public RouteLeg solve(CityGraph graph, FifoCostModel costModel, int fromNode, int toNode,
                          int departTick, StatsCounter stats) {
        return solve(graph, costModel, fromNode, toNode, departTick, stats, null);
    }

    public RouteLeg solve(CityGraph graph, FifoCostModel costModel, int fromNode, int toNode,
                          int departTick, StatsCounter stats, Set<Integer> exploredOut) {
        if (fromNode == toNode) {
            if (exploredOut != null) exploredOut.add(fromNode);
            return new RouteLeg(fromNode, toNode, List.of(fromNode), departTick, departTick, 0);
        }
        if (graph == null || costModel == null || graph.getNode(fromNode) == null || graph.getNode(toNode) == null) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        CityNode goal = graph.getNode(toNode);
        Map<Integer, Integer> bestArr = new HashMap<>();
        Map<Integer, Integer> parentNode = new HashMap<>();
        Map<Integer, CityEdge> parentEdge = new HashMap<>();
        PriorityQueue<State> pq = new PriorityQueue<>(Comparator.comparingDouble(State::fScore));

        bestArr.put(fromNode, departTick);
        pq.offer(new State(
                fromNode,
                departTick,
                departTick + heuristic(graph.getNode(fromNode), goal, graph.getMaxSpeedMps())
        ));

        while (!pq.isEmpty()) {
            State cur = pq.poll();
            if (stats != null) {
                stats.heapPops++;
            }
            if (cur.arrivalTick() > bestArr.getOrDefault(cur.nodeId(), Integer.MAX_VALUE)) {
                continue;
            }
            if (stats != null) {
                stats.nodesExpanded++;
            }
            if (exploredOut != null) {
                exploredOut.add(cur.nodeId());
            }
            if (cur.nodeId() == toNode) {
                break;
            }

            for (CityEdge e : graph.outgoing(cur.nodeId())) {
                if (e.isClosed()) {
                    continue;
                }
                int nextArr = costModel.arrivalTime(e, cur.arrivalTick());
                if (nextArr < Integer.MAX_VALUE && nextArr < bestArr.getOrDefault(e.getTo(), Integer.MAX_VALUE)) {
                    bestArr.put(e.getTo(), nextArr);
                    parentNode.put(e.getTo(), cur.nodeId());
                    parentEdge.put(e.getTo(), e);
                    double h = heuristic(graph.getNode(e.getTo()), goal, graph.getMaxSpeedMps());
                    pq.offer(new State(e.getTo(), nextArr, nextArr + h));
                }
            }
        }

        if (!bestArr.containsKey(toNode) || bestArr.get(toNode) == Integer.MAX_VALUE) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        List<Integer> path = new ArrayList<>();
        List<CityEdge> edges = new ArrayList<>();
        for (Integer cur = toNode; cur != null; cur = parentNode.get(cur)) {
            path.add(cur);
            if (cur.equals(fromNode)) {
                break;
            }
            CityEdge used = parentEdge.get(cur);
            if (used != null) {
                edges.add(used);
            }
        }
        Collections.reverse(path);
        Collections.reverse(edges);

        int simTick = departTick;
        int totalTramWait = 0;
        for (CityEdge edge : edges) {
            int travel = costModel.edgeTravelTicks(edge, simTick);
            if (travel < Integer.MAX_VALUE) {
                int arrBeforeTram = simTick + travel;
                int wait = costModel.getTramSchedule().tramWaitTicks(edge.getTo(), arrBeforeTram);
                totalTramWait += wait;
            }
            simTick = costModel.arrivalTime(edge, simTick);
        }

        return new RouteLeg(fromNode, toNode, path, departTick, bestArr.get(toNode), totalTramWait);
    }

    private double heuristic(CityNode a, CityNode b, double maxSpeedMps) {
        if (a == null || b == null || maxSpeedMps <= 0.0) {
            return 0.0;
        }
        return Math.hypot(a.x() - b.x(), a.y() - b.y()) / maxSpeedMps;
    }
}