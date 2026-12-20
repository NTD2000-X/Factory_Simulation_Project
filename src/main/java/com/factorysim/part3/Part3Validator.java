package com.factorysim.part3;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.Vehicle;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** [M3-3.2] Independent tick-by-tick trajectory validator & FIFO monotonicity checker. */
public class Part3Validator {
    public ValidationReport verifyFifo(CityGraph graph, FifoCostModel costModel, int maxTick) {
        ValidationReport report = new ValidationReport("Part 3 (FIFO Property)");
        for (CityEdge e : graph.getEdges().values()) {
            if (e.isClosed()) continue;
            int prev = costModel.arrivalTime(e, 0);
            for (int t = 1; t <= maxTick; t++) {
                int cur = costModel.arrivalTime(e, t);
                if (cur < prev) {
                    report.addViolation("FIFO violated on edge " + e.getId() + " at tick " + t + " (prev=" + prev + ", cur=" + cur + ")");
                    break;
                }
                prev = cur;
            }
        }
        return report;
    }

    public ValidationReport verifyRoute(CityGraph graph, FifoCostModel costModel, Route route) {
        ValidationReport report = new ValidationReport("Part 3 (Route Replay)");
        for (RouteLeg leg : route.legs()) {
            if (leg.nodePath().isEmpty()) {
                report.addViolation("Empty path from " + leg.fromStop() + " to " + leg.toStop());
                continue;
            }
            int simTick = leg.departTick();
            for (int i = 0; i + 1 < leg.nodePath().size(); i++) {
                int u = leg.nodePath().get(i);
                int v = leg.nodePath().get(i + 1);
                CityEdge match = graph.outgoing(u).stream()
                        .filter(e -> e.getTo() == v && !e.isClosed())
                        .findFirst()
                        .orElse(null);
                if (match == null) {
                    report.addViolation("Illegal or closed edge in route: " + u + " -> " + v);
                    break;
                }
                simTick = costModel.arrivalTime(match, simTick);
            }
            if (simTick != leg.arriveTick()) {
                report.addViolation("Arrival mismatch on leg " + leg.fromStop() + "->" + leg.toStop()
                        + ": planned=" + leg.arriveTick() + ", simulated=" + simTick);
            }
        }
        return report;
    }

    /** Full independent Part 3 invariant check for Tab 3 UI & Week 3 E2E smoke test. */
    public ValidationReport verifyEngineState(CityRoutingEngineImpl engine, int currentTick) {
        ValidationReport report = new ValidationReport("Part 3 (City Routing)");
        CityGraph graph = engine.getGraph();
        FifoCostModel costModel = engine.getCostModel();

        // 1. FIFO monotonicity check over [0..max(200, currentTick)]
        ValidationReport fifo = verifyFifo(graph, costModel, Math.max(200, currentTick));
        fifo.getViolations().forEach(report::addViolation);

        // 2. Verify completed routes matching the current graph version replay identically
        //    (avoids falsely replaying already-finished historical trips against later closures/jams)
        int liveVersion = graph.getGraphEventVersion();
        for (Route r : engine.getCompletedRoutes()) {
            if (r.graphVersionUsed() == liveVersion) {
                ValidationReport rr = verifyRoute(graph, costModel, r);
                rr.getViolations().forEach(report::addViolation);
            }
        }

        // 3. Verify active vehicles have valid node IDs and no duplicate delivered orders
        Collection<CityRoutingEngineImpl.ActiveDispatch> active = engine.getActiveDispatches().values();
        for (CityRoutingEngineImpl.ActiveDispatch d : active) {
            Vehicle v = d.getTrip().vehicle();
            if (graph.getNode(v.getCurrentNode()) == null || graph.getNode(v.getNextNode()) == null) {
                report.addViolation("Vehicle " + v.getCarId() + " has invalid node coordinates");
            }
            for (RouteLeg leg : d.getRoute().legs()) {
                if (leg.arriveTick() == Integer.MAX_VALUE) {
                    report.addViolation("Vehicle " + v.getCarId() + " has unreachable stop " + leg.toStop());
                }
            }
        }

        List<Order> delivered = engine.getDeliveredOrders();
        Set<String> seenOrderIds = new HashSet<>();
        for (Order o : delivered) {
            if (!seenOrderIds.add(o.getOrderId())) {
                report.addViolation("Duplicate delivery detected for order " + o.getOrderId());
            }
        }
        return report;
    }
}