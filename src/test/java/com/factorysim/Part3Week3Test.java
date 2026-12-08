package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.Part3Validator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part3Week3Test {

    @Test
    void testWeek3PlanDispatchAndDynamicRerouteWithoutTeleportation() {
        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);
        Part3Validator validator = new Part3Validator();
        StatsCounter stats = new StatsCounter();

        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                graph.getDepotNodeId()
        );
        assertFalse(trips.isEmpty(), "Sample trips must load cleanly");

        Trip firstTrip = trips.get(0);
        Route initialRoute = engine.planTrip(firstTrip, 0, stats);
        assertEquals(firstTrip.assignedOrders().size(), initialRoute.orderedOrders().size());
        assertTrue(initialRoute.totalTravelTicks() < Integer.MAX_VALUE);

        engine.dispatchVehicle(firstTrip, initialRoute, 0);

        // Advance 2 ticks so the van is actively mid-route
        engine.stepVehicles(1);
        engine.stepVehicles(2);
        int nodeBeforeClosure = firstTrip.vehicle().getCurrentNode();
        int nextBeforeClosure = firstTrip.vehicle().getNextNode();

        // Close an upcoming edge on the van's active route
        int edgeToClose = -1;
        for (var leg : initialRoute.legs()) {
            if (leg.nodePath().size() >= 3) {
                int u = leg.nodePath().get(1);
                int v = leg.nodePath().get(2);
                for (var e : graph.outgoing(u)) {
                    if (e.getTo() == v) {
                        edgeToClose = e.getId();
                        break;
                    }
                }
            }
            if (edgeToClose != -1) break;
        }

        if (edgeToClose != -1) {
            TrafficEvent closure = new TrafficEvent(
                    "TEST-CLOSE", TrafficEvent.TrafficEventType.CLOSURE, edgeToClose, null, 1.0, 2, 500
            );
            engine.applyEvent(closure, 2, stats);
        }

        // Verify zero mid-edge teleportation immediately after replan
        assertEquals(nodeBeforeClosure, firstTrip.vehicle().getCurrentNode());
        assertEquals(nextBeforeClosure, firstTrip.vehicle().getNextNode());

        // Step until vehicle finishes all deliveries and returns to depot
        for (int t = 3; t <= 400; t++) {
            engine.stepVehicles(t);
            if (engine.getActiveDispatches().isEmpty()) {
                break;
            }
        }

        assertTrue(engine.getActiveDispatches().isEmpty(), "Van must complete route and return to depot");
        assertEquals(firstTrip.assignedOrders().size(), engine.getDeliveredOrders().size());

        ValidationReport report = validator.verifyEngineState(engine, 400);
        assertTrue(report.isValid(), "Part3Validator violations: " + report.getViolations());
    }
}