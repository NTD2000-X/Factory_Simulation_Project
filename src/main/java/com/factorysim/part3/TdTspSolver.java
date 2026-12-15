package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.RouteLeg;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M3-3.1 / M3-4.1] Time-Dependent Multi-Stop Sequencing:
 *  - Heuristic: Time-Dependent Nearest-Neighbor + Time-Recomputed 2-Opt
 *  - Exact Oracle (Week 4): Time-Dependent Held-Karp Bitmask DP O(k^2 * 2^k) for k <= 12
 */
public class TdTspSolver {
    public static final int MAX_HELD_KARP_STOPS = 12;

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
        INPUT_ORDER,
        HELD_KARP_EXACT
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

        if (seqMode == SequencerMode.HELD_KARP_EXACT) {
            return sequenceStopsHeldKarpExact(graph, costModel, startNode, orders, startTick, routingMode, stats);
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

    /**
     * [M3-4.1] Exact Time-Dependent Held-Karp Bitmask DP Oracle in O(k^2 * 2^k).
     * Minimizes total closed-tour completion tick (startNode -> all k stops -> depot).
     * Automatically falls back to NN + 2-Opt if k > MAX_HELD_KARP_STOPS (12).
     */
    public List<Order> sequenceStopsHeldKarpExact(CityGraph graph, FifoCostModel costModel,
                                                  List<Order> orders, int startTick, StatsCounter stats) {
        return sequenceStopsHeldKarpExact(
                graph, costModel, graph.getDepotNodeId(), orders, startTick, RoutingMode.TD_ASTAR, stats
        );
    }

    public List<Order> sequenceStopsHeldKarpExact(CityGraph graph, FifoCostModel costModel,
                                                  int startNode, List<Order> orders, int startTick,
                                                  RoutingMode routingMode, StatsCounter stats) {
        if (orders == null || orders.size() <= 1) {
            return orders == null ? List.of() : new ArrayList<>(orders);
        }
        int k = orders.size();
        if (k > MAX_HELD_KARP_STOPS) {
            return sequenceStopsHeuristic(
                    graph, costModel, startNode, orders, startTick, routingMode, SequencerMode.NN_TWO_OPT, stats
            );
        }

        int numMasks = 1 << k;
        int[][] dp = new int[numMasks][k];
        int[][] parent = new int[numMasks][k];
        for (int m = 0; m < numMasks; m++) {
            Arrays.fill(dp[m], Integer.MAX_VALUE);
            Arrays.fill(parent[m], -1);
        }

        Map<Long, RouteLeg> memo = new HashMap<>();

        // Base cases: startNode -> stop i at startTick
        for (int i = 0; i < k; i++) {
            int dest = orders.get(i).getDestNodeId();
            RouteLeg leg = queryLeg(graph, costModel, startNode, dest, startTick, routingMode, memo, stats);
            dp[1 << i][i] = leg.arriveTick();
            if (stats != null) stats.dpStates++;
        }

        // Transitions over subsets in increasing cardinality order
        for (int mask = 1; mask < numMasks; mask++) {
            for (int last = 0; last < k; last++) {
                if ((mask & (1 << last)) == 0) continue;
                int arrAtLast = dp[mask][last];
                if (arrAtLast == Integer.MAX_VALUE) continue;

                int fromNode = orders.get(last).getDestNodeId();
                for (int next = 0; next < k; next++) {
                    if ((mask & (1 << next)) != 0) continue;
                    int nextMask = mask | (1 << next);
                    int toNode = orders.get(next).getDestNodeId();

                    RouteLeg leg = queryLeg(graph, costModel, fromNode, toNode, arrAtLast, routingMode, memo, stats);
                    if (stats != null) stats.dpStates++;

                    if (leg.arriveTick() < dp[nextMask][next]) {
                        dp[nextMask][next] = leg.arriveTick();
                        parent[nextMask][next] = last;
                    }
                }
            }
        }

        // Close tour back to depot to pick the globally optimal final stop
        int fullMask = numMasks - 1;
        int depot = graph.getDepotNodeId();
        int bestFinalStop = -1;
        int bestReturnTick = Integer.MAX_VALUE;
        int bestLastStopTick = Integer.MAX_VALUE;

        for (int last = 0; last < k; last++) {
            int arrLast = dp[fullMask][last];
            if (arrLast == Integer.MAX_VALUE) continue;

            int lastNode = orders.get(last).getDestNodeId();
            RouteLeg retLeg = queryLeg(graph, costModel, lastNode, depot, arrLast, routingMode, memo, stats);
            int returnTick = retLeg.arriveTick();

            if (returnTick < bestReturnTick || (returnTick == bestReturnTick && arrLast < bestLastStopTick)) {
                bestReturnTick = returnTick;
                bestLastStopTick = arrLast;
                bestFinalStop = last;
            }
        }

        // If no tour can return to depot cleanly, fall back to heuristic
        if (bestFinalStop == -1) {
            return sequenceStopsHeuristic(
                    graph, costModel, startNode, orders, startTick, routingMode, SequencerMode.NN_TWO_OPT, stats
            );
        }

        // Reconstruct optimal stop sequence backwards
        List<Order> optimalOrder = new ArrayList<>(k);
        int mask = fullMask;
        int cur = bestFinalStop;
        while (cur != -1) {
            optimalOrder.add(orders.get(cur));
            int prev = parent[mask][cur];
            mask ^= (1 << cur);
            cur = prev;
        }
        Collections.reverse(optimalOrder);
        return optimalOrder;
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
        RouteLeg retLeg = queryLeg(graph, costModel, curNode, graph.getDepotNodeId(), curTick, mode, memo, stats);
        return retLeg.arriveTick();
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
}