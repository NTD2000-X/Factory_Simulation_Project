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
import java.util.List;

/** [M3] Main Part 3 engine wiring FIFO cost model, TD-A*, TD-TSP, route cache, and dynamic replanning. */
public class CityRoutingEngineImpl implements CityRoutingEngine {
    private final CityGraph graph;
    private final FifoCostModel costModel;
    private final TdAStarSolver aStar = new TdAStarSolver();
    private final TdDijkstraSolver tdDijkstra = new TdDijkstraSolver();
    private final StaticDijkstraBaseline staticBaseline = new StaticDijkstraBaseline();
    private final TdTspSolver tspSolver = new TdTspSolver();

    public CityRoutingEngineImpl(CityGraph graph) {
        this.graph = graph;
        this.costModel = new FifoCostModel(new TramSchedule(graph.getTramLines()));
    }

    @Override
    public RouteLeg planRoute(int fromNode, int toNode, int departTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        RouteLeg leg = aStar.solve(graph, costModel, fromNode, toNode, departTick, stats);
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
        List<Order> ordered = tspSolver.sequenceStopsHeuristic(graph, costModel, trip.assignedOrders(), startTick, stats);
        List<Integer> stopNodes = ordered.stream().map(Order::getDestNodeId).toList();
        List<RouteLeg> legs = new ArrayList<>();

        int curNode = graph.getDepotNodeId();
        int curTick = startTick;
        int totalTramWait = 0;

        for (int stop : stopNodes) {
            RouteLeg leg = planRoute(curNode, stop, curTick, stats);
            legs.add(leg);
            curNode = stop;
            curTick = leg.arriveTick();
            totalTramWait += leg.tramWaitTicks();
        }
        return new Route(
                trip.tripId(),
                stopNodes,
                ordered,
                legs,
                Math.max(0, curTick - startTick),
                totalTramWait,
                graph.getGraphEventVersion()
        );
    }

    @Override
    public void dispatchVehicle(Trip trip, Route route, int currentTick) {
        trip.vehicle().setState(Vehicle.VehicleState.EN_ROUTE);
    }

    @Override
    public ReplanReport applyEvent(TrafficEvent event, int currentTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        graph.bumpEventVersion();
        CityEdge edge = graph.getEdge(event.edgeId());
        if (edge != null && event.type() != null) {
            switch (event.type()) {
                case CLOSURE -> edge.setClosed(true);
                case REOPEN -> edge.setClosed(false);
                case JAM -> costModel.addJam(event);
                case TRAM_SHIFT -> {} // Handled in Week 3
            }
        }
        double elapsedMs = (System.nanoTime() - t0) / 1_000_000.0;
        return new ReplanReport(event.eventId(), 0, elapsedMs);
    }

    @Override
    public List<Vehicle> stepVehicles(int currentTick) {
        return Collections.emptyList();
    }

    public CityGraph getGraph() { return graph; }
    public FifoCostModel getCostModel() { return costModel; }
}