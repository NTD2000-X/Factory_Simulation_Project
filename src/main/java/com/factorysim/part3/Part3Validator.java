package com.factorysim.part3;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;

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
                CityEdge match = graph.outgoing(u).stream().filter(e -> e.getTo() == v && !e.isClosed()).findFirst().orElse(null);
                if (match == null) {
                    report.addViolation("Illegal or closed edge in route: " + u + " -> " + v);
                    break;
                }
                simTick = costModel.arrivalTime(match, simTick);
            }
            if (simTick != leg.arriveTick()) {
                report.addViolation("Arrival mismatch on leg " + leg.fromStop() + "->" + leg.toStop() + ": planned=" + leg.arriveTick() + ", simulated=" + simTick);
            }
        }
        return report;
    }
}
