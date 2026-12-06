package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.RouteLeg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** [M3-2.1] Exact Time-Dependent Dijkstra O((V + E) log V) under FIFO edge costs. */
public class TdDijkstraSolver {
    private record State(int nodeId, int arrivalTick) {}

    public RouteLeg solve(CityGraph graph, FifoCostModel costModel, int fromNode, int toNode,
                          int departTick, StatsCounter stats) {
        if (fromNode == toNode) {
            return new RouteLeg(fromNode, toNode, List.of(fromNode), departTick, departTick, 0);
        }
        if (graph == null || costModel == null || graph.getNode(fromNode) == null || graph.getNode(toNode) == null) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        Map<Integer, Integer> bestArr = new HashMap<>();
        Map<Integer, Integer> parentNode = new HashMap<>();
        Map<Integer, CityEdge> parentEdge = new HashMap<>();
        PriorityQueue<State> pq = new PriorityQueue<>(Comparator.comparingInt(State::arrivalTick));

        bestArr.put(fromNode, departTick);
        pq.offer(new State(fromNode, departTick));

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
                    pq.offer(new State(e.getTo(), nextArr));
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
}