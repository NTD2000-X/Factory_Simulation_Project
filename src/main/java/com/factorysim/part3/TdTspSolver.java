package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.RouteLeg;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M3-3.1 / M3-4.1] Time-Dependent Multi-Stop Sequencing:
 * Time-Dependent Nearest-Neighbor + Cheapest Insertion + Time-Recomputed 2-Opt.
 */
public class TdTspSolver {
    private final TdAStarSolver aStar = new TdAStarSolver();
    private final TdDijkstraSolver tdDijkstra = new TdDijkstraSolver();
    private final StaticDijkstraBaseline staticBaseline = new StaticDijkstraBaseline();

    public enum RoutingMode {
        TD_ASTAR,
        TD_DIJKSTRA,
        STATIC_BASELINE
    }

    public enum SequencerMode {
        NN_TWO_OPT,
        NEAREST_FIRST,
        INPUT_ORDER
    }

    /** Convenience overload starting from the graph depot using TD-A* + NN + 2-Opt. */
    public List<Order> sequenceStopsHeuristic(CityGraph graph, FifoCostModel costModel,
                                              List<Order> orders, int startTick, StatsCounter stats) {
        return sequenceStopsHeuristic(
                graph, costModel, graph.getDepotNodeId(), orders, startTick,
                RoutingMode.TD_ASTAR, SequencerMode.NN_TWO_OPT, stats
        );
    }

    /** Sequences remaining orders starting from arbitrary startNode at startTick. */
    public List<Order> sequenceStopsHeuristic(CityGraph graph, FifoCostModel costModel,
                                              int startNode, List<Order> orders, int startTick,
                                              RoutingMode routingMode, SequencerMode seqMode,
                                              StatsCounter stats) {
        if (orders == null || orders.size() <= 1 || seqMode == SequencerMode.INPUT_ORDER) {
            return orders == null ? List.of() : new ArrayList<>(orders);
        }

        Map<Long, RouteLeg> memo = new HashMap<>();

        // 1. Time-Dependent Nearest-Neighbor construction
        List<Order> unvisited = new ArrayList<>(orders);
        List<Order> tour = new ArrayList<>(orders.size());
        int curNode = startNode;
        int curTick = startTick;

        while (!unvisited.isEmpty()) {
            Order bestOrder = null;
            int bestArr = Integer.MAX_VALUE;
            int bestIdx = 0;

            for (int i = 0; i < unvisited.size(); i++) {
                Order candidate = unvisited.get(i);
                RouteLeg leg = queryLeg(graph, costModel, curNode, candidate.getDestNodeId(), curTick, routingMode, memo, stats);
                if (leg.arriveTick() < bestArr) {
                    bestArr = leg.arriveTick();
                    bestOrder = candidate;
                    bestIdx = i;
                }
            }

            if (bestOrder == null) {
                bestOrder = unvisited.get(0);
                bestIdx = 0;
            }
            tour.add(bestOrder);
            unvisited.remove(bestIdx);
            curNode = bestOrder.getDestNodeId();
            if (bestArr < Integer.MAX_VALUE) {
                curTick = bestArr;
            }
        }

        if (seqMode == SequencerMode.NEAREST_FIRST || tour.size() < 3) {
            return tour;
        }

        // 2. Time-Dependent 2-Opt local search (re-evaluates timestamps forward on every candidate reversal)
        int bestCompletion = evaluateTourCompletion(graph, costModel, startNode, tour, startTick, routingMode, memo, stats);
        boolean improved = true;
        int maxPasses = 15;
        int pass = 0;

        while (improved && pass < maxPasses) {
            improved = false;
            pass++;
            for (int i = 0; i < tour.size() - 1; i++) {
                for (int j = i + 1; j < tour.size(); j++) {
                    List<Order> candidate = new ArrayList<>(tour);
                    Collections.reverse(candidate.subList(i, j + 1));
                    int candCompletion = evaluateTourCompletion(
                            graph, costModel, startNode, candidate, startTick, routingMode, memo, stats
                    );
                    if (candCompletion < bestCompletion) {
                        tour = candidate;
                        bestCompletion = candCompletion;
                        improved = true;
                    }
                }
            }
        }

        return tour;
    }

    private int evaluateTourCompletion(CityGraph graph, FifoCostModel costModel,
                                       int startNode, List<Order> tour, int startTick,
                                       RoutingMode mode, Map<Long, RouteLeg> memo, StatsCounter stats) {
        int curNode = startNode;
        int curTick = startTick;
        for (Order o : tour) {
            RouteLeg leg = queryLeg(graph, costModel, curNode, o.getDestNodeId(), curTick, mode, memo, stats);
            if (leg.arriveTick() == Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
            curNode = o.getDestNodeId();
            curTick = leg.arriveTick();
        }
        return curTick;
    }

    private RouteLeg queryLeg(CityGraph graph, FifoCostModel costModel,
                              int from, int to, int departTick,
                              RoutingMode mode, Map<Long, RouteLeg> memo, StatsCounter stats) {
        long key = (((long) from & 0xFFFFFL) << 44) | (((long) to & 0xFFFFFL) << 24) | (departTick & 0xFFFFFFL);
        RouteLeg cached = memo.get(key);
        if (cached != null) {
            if (stats != null) stats.cacheHits++;
            return cached;
        }
        if (stats != null) stats.cacheMisses++;

        RouteLeg leg = switch (mode) {
            case TD_ASTAR -> aStar.solve(graph, costModel, from, to, departTick, stats);
            case TD_DIJKSTRA -> tdDijkstra.solve(graph, costModel, from, to, departTick, stats);
            case STATIC_BASELINE -> staticBaseline.planStaticRoute(graph, from, to, departTick, stats);
        };
        memo.put(key, leg);
        return leg;
    }

    public List<Order> sequenceStopsHeldKarpExact(CityGraph graph, FifoCostModel costModel,
                                                  List<Order> orders, int startTick, StatsCounter stats) {
        // Week 4 [M3-4.1] Extension placeholder
        return sequenceStopsHeuristic(graph, costModel, orders, startTick, stats);
    }
}