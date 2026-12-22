package com.factorysim.part3;

import com.factorysim.core.contracts.CityRoutingEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M3-3.1 / M3-3.2 / M3-4.1] Main Part 3 engine wiring FIFO cost model, TD-A*, TD-Dijkstra,
 * Static Baseline, TD-TSP (2-Opt + Held-Karp), VersionedRouteCache, DynamicReplanner,
 * and tick-by-tick vehicle execution.
 */
public class CityRoutingEngineImpl implements CityRoutingEngine {
    public static final class ActiveDispatch {
        private final Trip trip;
        private Route route;
        private Route baselineStaticRoute;
        private final List<Integer> fullNodePath = new ArrayList<>();
        private final List<Integer> traversedNodes = new ArrayList<>();
        private final List<Route> previousRoutes = new ArrayList<>();
        private int pathCursor = 0;
        private int edgeDepartTick = 0;
        private int totalSimulatedTicks = 0;
        private int totalTramWaitSuffered = 0;

        public ActiveDispatch(Trip trip, Route route) {
            this.trip = trip;
            setRoute(route);
        }

        public void setRoute(Route newRoute) {
            if (this.route != null) {
                this.previousRoutes.add(this.route);
            }
            this.route = newRoute;
            this.fullNodePath.clear();
            for (RouteLeg leg : newRoute.legs()) {
                for (int nodeId : leg.nodePath()) {
                    if (fullNodePath.isEmpty() || fullNodePath.get(fullNodePath.size() - 1) != nodeId) {
                        fullNodePath.add(nodeId);
                    }
                }
            }
            this.pathCursor = 0;
        }

        public Trip getTrip() { return trip; }
        public Route getRoute() { return route; }
        public Route getBaselineStaticRoute() { return baselineStaticRoute; }
        public void setBaselineStaticRoute(Route r) { this.baselineStaticRoute = r; }
        public List<Integer> getFullNodePath() { return Collections.unmodifiableList(fullNodePath); }
        public List<Integer> getTraversedNodes() { return Collections.unmodifiableList(traversedNodes); }
        public List<Route> getPreviousRoutes() { return Collections.unmodifiableList(previousRoutes); }
        public int getTotalSimulatedTicks() { return totalSimulatedTicks; }
        public int getTotalTramWaitSuffered() { return totalTramWaitSuffered; }
        public int getPathCursor() { return pathCursor; }
        public int getEdgeDepartTick() { return edgeDepartTick; }
    }

    private final CityGraph graph;
    private final FifoCostModel costModel;
    private final TdAStarSolver aStar = new TdAStarSolver();
    private final TdDijkstraSolver tdDijkstra = new TdDijkstraSolver();
    private final StaticDijkstraBaseline staticBaseline = new StaticDijkstraBaseline();
    private final TdTspSolver tspSolver = new TdTspSolver();
    private final DynamicReplanner replanner = new DynamicReplanner(tspSolver);
    private final VersionedRouteCache routeCache = new VersionedRouteCache();

    private TdTspSolver.RoutingMode routingMode = TdTspSolver.RoutingMode.TD_ASTAR;
    private TdTspSolver.SequencerMode sequencerMode = TdTspSolver.SequencerMode.NN_TWO_OPT;

    private final Map<String, ActiveDispatch> activeDispatches = new LinkedHashMap<>();
    private final List<Route> completedRoutes = new ArrayList<>();
    private final List<Order> deliveredOrders = new ArrayList<>();
    private final Set<Integer> lastExploredNodes = new HashSet<>();

    private int cumulativeStaticTime = 0;
    private int cumulativeProposedTime = 0;

    public CityRoutingEngineImpl(CityGraph graph) {
        this.graph = graph;
        this.costModel = new FifoCostModel(new TramSchedule(graph.getTramLines()));
        this.replanner.setRouteCache(routeCache);
    }

    public void setRoutingMode(TdTspSolver.RoutingMode mode) {
        this.routingMode = mode;
    }

    public TdTspSolver.RoutingMode getRoutingMode() {
        return routingMode;
    }

    public void setSequencerMode(TdTspSolver.SequencerMode mode) {
        this.sequencerMode = mode;
    }

    public TdTspSolver.SequencerMode getSequencerMode() {
        return sequencerMode;
    }

    public VersionedRouteCache getRouteCache() {
        return routeCache;
    }

    private RouteLeg solveLegCached(int fromNode, int toNode, int departTick,
                                    StatsCounter stats, Set<Integer> exploredOut) {
        int version = graph.getGraphEventVersion();
        RouteLeg cached = routeCache.getIfValid(fromNode, toNode, departTick, routingMode, version);
        if (cached != null) {
            if (stats != null) stats.cacheHits++;
            if (exploredOut != null) exploredOut.addAll(cached.nodePath());
            return cached;
        }
        if (stats != null) stats.cacheMisses++;

        RouteLeg leg = switch (routingMode) {
            case TD_ASTAR -> aStar.solve(graph, costModel, fromNode, toNode, departTick, stats, exploredOut);
            case TD_DIJKSTRA -> tdDijkstra.solve(graph, costModel, fromNode, toNode, departTick, stats);
            case STATIC_BASELINE -> staticBaseline.planStaticRoute(graph, fromNode, toNode, departTick, stats);
        };
        routeCache.put(fromNode, toNode, departTick, routingMode, version, leg);
        return leg;
    }

    @Override
    public RouteLeg planRoute(int fromNode, int toNode, int departTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        lastExploredNodes.clear();
        RouteLeg leg = solveLegCached(fromNode, toNode, departTick, stats, lastExploredNodes);
        if (stats != null) {
            stats.recordLatencyMs((System.nanoTime() - t0) / 1_000_000.0);
        }
        return leg;
    }

    public RouteLeg planRouteTdDijkstra(int fromNode, int toNode, int departTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        RouteLeg leg = tdDijkstra.solve(graph, costModel, fromNode, toNode, departTick, stats);
        if (stats != null) {
            stats.recordLatencyMs((System.nanoTime() - t0) / 1_000_000.0);
        }
        return leg;
    }

    public RouteLeg planStaticBaselineRoute(int fromNode, int toNode, int departTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        RouteLeg leg = staticBaseline.planStaticRoute(graph, fromNode, toNode, departTick, stats);
        if (stats != null) {
            stats.recordLatencyMs((System.nanoTime() - t0) / 1_000_000.0);
        }
        return leg;
    }

    @Override
    public Route planTrip(Trip trip, int startTick, StatsCounter stats) {
        lastExploredNodes.clear();
        int depot = graph.getDepotNodeId();
        List<Order> ordered = tspSolver.sequenceStopsHeuristic(
                graph, costModel, depot, trip.assignedOrders(), startTick, routingMode, sequencerMode, stats
        );
        List<Integer> stopNodes = ordered.stream().map(Order::getDestNodeId).toList();
        List<RouteLeg> legs = new ArrayList<>();

        int curNode = depot;
        int curTick = startTick;
        int totalTramWait = 0;

        for (int stop : stopNodes) {
            Set<Integer> legExplored = new HashSet<>();
            long t0 = System.nanoTime();
            RouteLeg leg = solveLegCached(curNode, stop, curTick, stats, legExplored);
            if (stats != null) {
                stats.recordLatencyMs((System.nanoTime() - t0) / 1_000_000.0);
            }
            lastExploredNodes.addAll(legExplored);
            legs.add(leg);
            if (leg.arriveTick() == Integer.MAX_VALUE) {
                curTick = Integer.MAX_VALUE;
                break;
            }
            curNode = stop;
            curTick = leg.arriveTick();
            totalTramWait += leg.tramWaitTicks();
        }

        // Return to depot leg
        if (curTick < Integer.MAX_VALUE && curNode != depot) {
            Set<Integer> retExplored = new HashSet<>();
            RouteLeg retLeg = solveLegCached(curNode, depot, curTick, stats, retExplored);
            lastExploredNodes.addAll(retExplored);
            legs.add(retLeg);
            if (retLeg.arriveTick() < Integer.MAX_VALUE) {
                curTick = retLeg.arriveTick();
                totalTramWait += retLeg.tramWaitTicks();
            } else {
                curTick = Integer.MAX_VALUE;
            }
        }

        int totalTicks = (curTick == Integer.MAX_VALUE) ? Integer.MAX_VALUE : Math.max(0, curTick - startTick);
        return new Route(
                trip.tripId(),
                stopNodes,
                ordered,
                legs,
                totalTicks,
                totalTramWait,
                graph.getGraphEventVersion()
        );
    }

    /** Computes what a static baseline route would suffer in real dynamic simulation for KPI delta display. */
    public int evaluateStaticBaselineRealTime(Trip trip, int startTick) {
        int curNode = graph.getDepotNodeId();
        int simTick = startTick;
        List<Integer> stops = new ArrayList<>();
        for (Order o : trip.assignedOrders()) {
            stops.add(o.getDestNodeId());
        }
        stops.add(graph.getDepotNodeId());

        for (int target : stops) {
            RouteLeg staticLeg = staticBaseline.planStaticRoute(graph, curNode, target, simTick, null);
            if (staticLeg.nodePath().isEmpty()) {
                return Integer.MAX_VALUE;
            }
            for (int i = 0; i + 1 < staticLeg.nodePath().size(); i++) {
                int u = staticLeg.nodePath().get(i);
                int v = staticLeg.nodePath().get(i + 1);
                CityEdge edge = findEdge(u, v);
                if (edge == null || edge.isClosed()) {
                    return Integer.MAX_VALUE;
                }
                simTick = costModel.arrivalTime(edge, simTick);
            }
            curNode = target;
        }
        return simTick - startTick;
    }

    @Override
    public void dispatchVehicle(Trip trip, Route route, int currentTick) {
        Vehicle v = trip.vehicle();
        int depot = graph.getDepotNodeId();
        v.setCurrentNode(depot);
        v.setNextNode(depot);
        v.setEtaNextNode(currentTick);
        v.setState(Vehicle.VehicleState.EN_ROUTE);

        if (v.getCargoStack().isEmpty() && route.orderedOrders() != null) {
            List<Order> seq = route.orderedOrders();
            for (int i = seq.size() - 1; i >= 0; i--) {
                Order o = seq.get(i);
                o.setState(Order.OrderState.LOADED);
                v.getCargoStack().push(o);
            }
        }

        ActiveDispatch dispatch = new ActiveDispatch(trip, route);
        dispatch.traversedNodes.add(depot);
        activeDispatches.put(v.getCarId(), dispatch);

        advanceVehicleNodeProgress(dispatch, currentTick);
    }

    @Override
    public ReplanReport applyEvent(TrafficEvent event, int currentTick, StatsCounter stats) {
        return applyStreetEvent(event, -1, currentTick, stats);
    }

    /**
     * Atomically applies a traffic event to both directions of a bidirectional street (if reverseEdgeId >= 0),
     * bumps graphEventVersion once, and replans affected or stalled active vehicles cleanly.
     */
    public ReplanReport applyStreetEvent(TrafficEvent event, int reverseEdgeId, int currentTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        graph.bumpEventVersion();

        boolean isReopen = false;
        if (event != null && event.type() != null) {
            switch (event.type()) {
                case CLOSURE -> {
                    CityEdge e1 = graph.getEdge(event.edgeId());
                    if (e1 != null) e1.setClosed(true);
                    if (reverseEdgeId >= 0) {
                        CityEdge e2 = graph.getEdge(reverseEdgeId);
                        if (e2 != null) e2.setClosed(true);
                    }
                }
                case REOPEN -> {
                    isReopen = true;
                    CityEdge e1 = graph.getEdge(event.edgeId());
                    if (e1 != null) e1.setClosed(false);
                    if (reverseEdgeId >= 0) {
                        CityEdge e2 = graph.getEdge(reverseEdgeId);
                        if (e2 != null) e2.setClosed(false);
                    }
                }
                case JAM -> {
                    costModel.addJam(event);
                    if (reverseEdgeId >= 0) {
                        costModel.addJam(new TrafficEvent(
                                event.eventId() + "-REV", event.type(), reverseEdgeId,
                                event.tramLineId(), event.multiplier(), event.startTick(), event.endTick()
                        ));
                    }
                }
                case TRAM_SHIFT -> {
                    int delta = (int) Math.round(event.multiplier());
                    if (delta == 0) delta = 4;
                    costModel.getTramSchedule().shiftTimetable(event.tramLineId(), delta);
                }
            }
        }

        int affected = 0;
        for (ActiveDispatch dispatch : activeDispatches.values()) {
            Vehicle v = dispatch.getTrip().vehicle();
            if (v.getState() != Vehicle.VehicleState.EN_ROUTE && v.getState() != Vehicle.VehicleState.RETURNING) {
                continue;
            }
            int eid = (event != null) ? event.edgeId() : -1;
            String tid = (event != null && event.type() == TrafficEvent.TrafficEventType.TRAM_SHIFT)
                    ? ((event.tramLineId() == null || event.tramLineId().isBlank()) ? "*" : event.tramLineId())
                    : (event != null ? event.tramLineId() : null);

            boolean stalled = dispatch.getRoute().totalTravelTicks() == Integer.MAX_VALUE;
            boolean hitPrimary = isRemainingPathAffected(dispatch, eid, tid);
            boolean hitReverse = (reverseEdgeId >= 0) && isRemainingPathAffected(dispatch, reverseEdgeId, null);
            if (!isReopen && !stalled && !hitPrimary && !hitReverse) {
                continue;
            }

            List<Order> undelivered = new ArrayList<>(v.getCargoStack());
            Route replanned = replanner.replanActiveVehicle(
                    graph, costModel, dispatch.getTrip(), dispatch.getRoute(),
                    undelivered, currentTick, dispatch.edgeDepartTick, routingMode, sequencerMode, stats
            );
            dispatch.setRoute(replanned);

            // Reorder LIFO stack to match new stop order so 0-rehandle invariant holds
            v.getCargoStack().clear();
            List<Order> newOrderSeq = replanned.orderedOrders();
            for (int i = newOrderSeq.size() - 1; i >= 0; i--) {
                v.getCargoStack().push(newOrderSeq.get(i));
            }
            // If van was sitting stalled at a node and a road reopened, start moving immediately
            if (v.getCurrentNode() == v.getNextNode() && replanned.totalTravelTicks() < Integer.MAX_VALUE) {
                advanceVehicleNodeProgress(dispatch, currentTick);
            }
            affected++;
        }

        double elapsedMs = (System.nanoTime() - t0) / 1_000_000.0;
        if (stats != null) {
            stats.recordLatencyMs(elapsedMs);
        }
        return new ReplanReport(event == null ? "EVENT" : event.eventId(), affected, elapsedMs);
    }

    @Override
    public List<Vehicle> stepVehicles(int currentTick) {
        List<Vehicle> returnedToDepot = new ArrayList<>();
        List<String> toRemoveCarIds = new ArrayList<>();

        for (ActiveDispatch dispatch : activeDispatches.values()) {
            Vehicle v = dispatch.getTrip().vehicle();
            dispatch.totalSimulatedTicks++;

            if (v.getCurrentNode() != v.getNextNode() && currentTick >= v.getEtaNextNode()) {
                v.setCurrentNode(v.getNextNode());
                if (dispatch.traversedNodes.isEmpty()
                        || dispatch.traversedNodes.get(dispatch.traversedNodes.size() - 1) != v.getCurrentNode()) {
                    dispatch.traversedNodes.add(v.getCurrentNode());
                }
                dispatch.pathCursor++;
            }

            if (v.getCurrentNode() == v.getNextNode()) {
                deliverOrdersAtCurrentNode(v, currentTick);
                advanceVehicleNodeProgress(dispatch, currentTick);

                if (v.getCargoStack().isEmpty()
                        && v.getCurrentNode() == graph.getDepotNodeId()
                        && v.getCurrentNode() == v.getNextNode()) {
                    v.setState(Vehicle.VehicleState.IDLE_AT_DEPOT);
                    completedRoutes.add(dispatch.getRoute());
                    cumulativeProposedTime += dispatch.totalSimulatedTicks;
                    int staticEst = evaluateStaticBaselineRealTime(dispatch.getTrip(), dispatch.getTrip().dispatchTick());
                    if (staticEst < Integer.MAX_VALUE) {
                        cumulativeStaticTime += staticEst;
                    }
                    returnedToDepot.add(v);
                    toRemoveCarIds.add(v.getCarId());
                }
            }
        }
        for (String carId : toRemoveCarIds) {
            activeDispatches.remove(carId);
        }
        return returnedToDepot;
    }

    private void deliverOrdersAtCurrentNode(Vehicle v, int currentTick) {
        Deque<Order> stack = v.getCargoStack();
        while (!stack.isEmpty() && stack.peek().getDestNodeId() == v.getCurrentNode()) {
            Order delivered = stack.pop();
            if (currentTick > delivered.getDeadlineTick()) {
                delivered.setState(Order.OrderState.LATE);
            } else {
                delivered.setState(Order.OrderState.DELIVERED);
            }
            deliveredOrders.add(delivered);
        }
        if (stack.isEmpty() && v.getState() == Vehicle.VehicleState.EN_ROUTE) {
            v.setState(Vehicle.VehicleState.RETURNING);
        }
    }

    private void advanceVehicleNodeProgress(ActiveDispatch dispatch, int currentTick) {
        Vehicle v = dispatch.getTrip().vehicle();
        List<Integer> path = dispatch.getFullNodePath();
        if (path.isEmpty() || dispatch.pathCursor + 1 >= path.size()) {
            v.setNextNode(v.getCurrentNode());
            v.setEtaNextNode(currentTick);
            return;
        }

        int u = path.get(dispatch.pathCursor);
        int next = path.get(dispatch.pathCursor + 1);
        CityEdge edge = findEdge(u, next);
        if (edge == null || edge.isClosed()) {
            v.setNextNode(u);
            v.setEtaNextNode(currentTick);
            return;
        }

        int arrTick = costModel.arrivalTime(edge, currentTick);
        int travelOnly = costModel.edgeTravelTicks(edge, currentTick);
        int wait = Math.max(0, arrTick - (currentTick + travelOnly));
        dispatch.totalTramWaitSuffered += wait;

        dispatch.edgeDepartTick = currentTick;
        v.setCurrentNode(u);
        v.setNextNode(next);
        v.setEtaNextNode(arrTick);
    }

    private CityEdge findEdge(int u, int v) {
        CityEdge best = null;
        int bestTicks = Integer.MAX_VALUE;
        for (CityEdge e : graph.outgoing(u)) {
            if (e.getTo() == v && !e.isClosed()) {
                int ticks = e.baseTravelTicks();
                if (ticks < bestTicks) {
                    bestTicks = ticks;
                    best = e;
                }
            }
        }
        return best;
    }


    private boolean isRemainingPathAffected(ActiveDispatch dispatch, int edgeId, String tramLineId) {
        List<Integer> path = dispatch.getFullNodePath();
        int start = Math.max(0, dispatch.pathCursor);
        for (int i = start; i + 1 < path.size(); i++) {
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
        return false;
    }

    public boolean hasStalledVehicles() {
        for (ActiveDispatch d : activeDispatches.values()) {
            if (d.getRoute().totalTravelTicks() == Integer.MAX_VALUE) {
                return true;
            }
        }
        return false;
    }

    public boolean areAllActiveVehiclesStalled() {
        if (activeDispatches.isEmpty()) return false;
        for (ActiveDispatch d : activeDispatches.values()) {
            if (d.getRoute().totalTravelTicks() < Integer.MAX_VALUE) {
                return false;
            }
        }
        return true;
    }

    public CityGraph getGraph() { return graph; }
    public FifoCostModel getCostModel() { return costModel; }
    public Map<String, ActiveDispatch> getActiveDispatches() { return Collections.unmodifiableMap(activeDispatches); }
    public List<Route> getCompletedRoutes() { return Collections.unmodifiableList(completedRoutes); }
    public List<Order> getDeliveredOrders() { return Collections.unmodifiableList(deliveredOrders); }
    public Set<Integer> getLastExploredNodes() { return Collections.unmodifiableSet(lastExploredNodes); }
    public int getCumulativeProposedTime() { return cumulativeProposedTime; }
    public int getCumulativeStaticTime() { return cumulativeStaticTime; }
}