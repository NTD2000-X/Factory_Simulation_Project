package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * [M3-3.1] Reactive mid-trip replanner preserving delivered stops and preventing mid-road teleportation.
 */
public class DynamicReplanner {
    private final TdTspSolver tspSolver;
    private VersionedRouteCache routeCache;

    public DynamicReplanner(TdTspSolver tspSolver) {
        this.tspSolver = tspSolver;
    }

    public void setRouteCache(VersionedRouteCache routeCache) {
        this.routeCache = routeCache;
    }

    /**
     * Replans remaining undelivered orders for an active vehicle without mid-edge teleportation.
     *
     * @param graph            city road graph
     * @param costModel        FIFO dynamic travel-time model
     * @param trip             original dispatched trip
     * @param currentRoute     active route before incident
     * @param remainingOrders  orders still undelivered in the vehicle's cargo stack
     * @param currentTick      current simulation tick
     * @param routingMode      TD_ASTAR / TD_DIJKSTRA / STATIC_BASELINE
     * @param sequencerMode    NN_TWO_OPT / NEAREST_FIRST / INPUT_ORDER
     * @param stats            operation counter
     * @return updated Route starting cleanly at the vehicle's current or next committed node
     */
    public Route replanActiveVehicle(CityGraph graph,
                                     FifoCostModel costModel,
                                     Trip trip,
                                     Route currentRoute,
                                     List<Order> remainingOrders,
                                     int currentTick,
                                     TdTspSolver.RoutingMode routingMode,
                                     TdTspSolver.SequencerMode sequencerMode,
                                     StatsCounter stats) {
        return replanActiveVehicle(graph, costModel, trip, currentRoute, remainingOrders,
                currentTick, currentTick, routingMode, sequencerMode, stats);
    }

    public Route replanActiveVehicle(CityGraph graph,
                                     FifoCostModel costModel,
                                     Trip trip,
                                     Route currentRoute,
                                     List<Order> remainingOrders,
                                     int currentTick,
                                     int edgeDepartTick,
                                     TdTspSolver.RoutingMode routingMode,
                                     TdTspSolver.SequencerMode sequencerMode,
                                     StatsCounter stats) {
        Vehicle v = trip.vehicle();
        boolean midEdge = v.getCurrentNode() != v.getNextNode();

        int anchorNode = midEdge ? v.getNextNode() : v.getCurrentNode();
        int anchorTick = midEdge ? Math.max(currentTick, v.getEtaNextNode()) : currentTick;

        // Edge case: if vehicle was mid-edge on an edge that just closed, allow finishing current traversal
        // or if anchorNode itself is disconnected, return explicit empty/unreachable leg cleanly.
        List<RouteLeg> newLegs = new ArrayList<>();
        if (midEdge) {
            newLegs.add(new RouteLeg(
                    v.getCurrentNode(),
                    v.getNextNode(),
                    List.of(v.getCurrentNode(), v.getNextNode()),
                    edgeDepartTick,
                    v.getEtaNextNode(),
                    0
            ));
        }

        // If vehicle is returning to depot after delivering all orders
        if (remainingOrders == null || remainingOrders.isEmpty()) {
            int depot = graph.getDepotNodeId();
            int finishTick = anchorTick;
            if (anchorNode != depot) {
                RouteLeg returnLeg = solveSingleLeg(graph, costModel, anchorNode, depot, anchorTick, routingMode, stats);
                newLegs.add(returnLeg);
                finishTick = returnLeg.arriveTick();
            }
            int totalRet = (finishTick == Integer.MAX_VALUE) ? Integer.MAX_VALUE : Math.max(0, finishTick - currentTick);
            return new Route(
                    trip.tripId(),
                    List.of(depot),
                    List.of(),
                    newLegs,
                    totalRet,
                    sumTramWait(newLegs),
                    graph.getGraphEventVersion()
            );
        }

        // Re-sequence remaining undelivered stops from anchorNode at anchorTick
        List<Order> reordered = tspSolver.sequenceStopsHeuristic(
                graph, costModel, anchorNode, remainingOrders, anchorTick, routingMode, sequencerMode, stats
        );
        List<Integer> stopNodes = new ArrayList<>();
        int cursorNode = anchorNode;
        int cursorTick = anchorTick;

        for (Order o : reordered) {
            int dest = o.getDestNodeId();
            stopNodes.add(dest);
            RouteLeg leg = solveSingleLeg(graph, costModel, cursorNode, dest, cursorTick, routingMode, stats);
            newLegs.add(leg);
            if (leg.arriveTick() == Integer.MAX_VALUE) {
                cursorTick = Integer.MAX_VALUE;
                break;
            }
            cursorNode = dest;
            cursorTick = leg.arriveTick();
        }

        // Append return leg to depot if all stops are reachable
        if (cursorTick < Integer.MAX_VALUE && cursorNode != graph.getDepotNodeId()) {
            RouteLeg returnLeg = solveSingleLeg(graph, costModel, cursorNode, graph.getDepotNodeId(), cursorTick, routingMode, stats);
            newLegs.add(returnLeg);
            cursorTick = returnLeg.arriveTick();
        }

        int totalTravel = (cursorTick == Integer.MAX_VALUE) ? Integer.MAX_VALUE : Math.max(0, cursorTick - currentTick);
        return new Route(
                trip.tripId(),
                stopNodes,
                reordered,
                newLegs,
                totalTravel,
                sumTramWait(newLegs),
                graph.getGraphEventVersion()
        );
    }

    /** Checks whether an active route touches a specific edgeId or tram crossing node. */
    public boolean routeAffectedBy(CityGraph graph, Route route, int edgeId, String tramLineId) {
        if (route == null) return false;
        for (RouteLeg leg : route.legs()) {
            List<Integer> path = leg.nodePath();
            for (int i = 0; i + 1 < path.size(); i++) {
                int u = path.get(i);
                int v = path.get(i + 1);
                if (edgeId >= 0) {
                    for (CityEdge e : graph.outgoing(u)) {
                        if (e.getTo() == v && e.getId() == edgeId) {
                            return true;
                        }
                    }
                }
                if (tramLineId != null && !tramLineId.isBlank()) {
                    var node = graph.getNode(v);
                    if (node != null && node.isTramCrossing()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private RouteLeg solveSingleLeg(CityGraph graph, FifoCostModel costModel,
                                    int from, int to, int departTick,
                                    TdTspSolver.RoutingMode mode, StatsCounter stats) {
        if (routeCache != null) {
            RouteLeg cached = routeCache.getIfValid(from, to, departTick, mode, graph.getGraphEventVersion());
            if (cached != null) {
                if (stats != null) stats.cacheHits++;
                return cached;
            }
            if (stats != null) stats.cacheMisses++;
        }
        RouteLeg leg = switch (mode) {
            case TD_ASTAR -> new TdAStarSolver().solve(graph, costModel, from, to, departTick, stats);
            case TD_DIJKSTRA -> new TdDijkstraSolver().solve(graph, costModel, from, to, departTick, stats);
            case STATIC_BASELINE -> new StaticDijkstraBaseline().planStaticRoute(graph, from, to, departTick, stats);
        };
        if (routeCache != null) {
            routeCache.put(from, to, departTick, mode, graph.getGraphEventVersion(), leg);
        }
        return leg;
    }

    private int sumTramWait(List<RouteLeg> legs) {
        int sum = 0;
        for (RouteLeg leg : legs) {
            sum += leg.tramWaitTicks();
        }
        return sum;
    }
}