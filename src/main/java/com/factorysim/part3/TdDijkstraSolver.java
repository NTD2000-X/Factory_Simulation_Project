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

    public RouteLeg solve(CityGraph graph, FifoCostModel costModel, int fromNode, int toNode, int departTick, StatsCounter stats) {
        Map<Integer, Integer> bestArr = new HashMap<>();
        Map<Integer, Integer> parent = new HashMap<>();
        PriorityQueue<State> pq = new PriorityQueue<>(Comparator.comparingInt(State::arrivalTick));

        bestArr.put(fromNode, departTick);
        pq.offer(new State(fromNode, departTick));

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
                    pq.offer(new State(e.getTo(), nextArr));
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
}
