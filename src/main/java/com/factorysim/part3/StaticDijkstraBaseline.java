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

/** [M3-2.1] Free-flow Static Dijkstra baseline (ignores live traffic and tram schedules). */
public class StaticDijkstraBaseline {
    private record State(int nodeId, long arrivalTick) {}

    public RouteLeg planStaticRoute(CityGraph graph, int fromNode, int toNode, int departTick, StatsCounter stats) {
        if (fromNode == toNode) {
            return new RouteLeg(fromNode, toNode, List.of(fromNode), departTick, departTick, 0);
        }
        if (graph == null || graph.getNode(fromNode) == null || graph.getNode(toNode) == null) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        Map<Integer, Long> bestArr = new HashMap<>();
        Map<Integer, Integer> parentNode = new HashMap<>();
        PriorityQueue<State> pq = new PriorityQueue<>(Comparator.comparingLong(State::arrivalTick));

        long start = Math.max(0L, departTick);
        bestArr.put(fromNode, start);
        pq.offer(new State(fromNode, start));

        while (!pq.isEmpty()) {
            State cur = pq.poll();
            if (stats != null) {
                stats.heapPops++;
            }

            long knownBest = bestArr.getOrDefault(cur.nodeId(), Long.MAX_VALUE);
            if (cur.arrivalTick() > knownBest) {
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
                int travel = e.baseTravelTicks();
                if (travel <= 0 || cur.arrivalTick() == Long.MAX_VALUE) {
                    continue;
                }
                long nextArr = cur.arrivalTick() + travel;
                if (nextArr < bestArr.getOrDefault(e.getTo(), Long.MAX_VALUE)) {
                    bestArr.put(e.getTo(), nextArr);
                    parentNode.put(e.getTo(), cur.nodeId());
                    pq.offer(new State(e.getTo(), nextArr));
                }
            }
        }

        long finalArr = bestArr.getOrDefault(toNode, Long.MAX_VALUE);
        if (finalArr == Long.MAX_VALUE || !parentNode.containsKey(toNode)) {
            return new RouteLeg(fromNode, toNode, List.of(), departTick, Integer.MAX_VALUE, 0);
        }

        List<Integer> path = new ArrayList<>();
        for (Integer cur = toNode; cur != null; cur = parentNode.get(cur)) {
            path.add(cur);
            if (cur == fromNode) {
                break;
            }
        }
        Collections.reverse(path);

        int clampedArr = finalArr >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) finalArr;
        return new RouteLeg(fromNode, toNode, path, departTick, clampedArr, 0);
    }
}