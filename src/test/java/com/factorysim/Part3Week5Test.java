package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.FifoCostModel;
import com.factorysim.part3.Part3BenchmarkSuite;
import com.factorysim.part3.Part3Validator;
import com.factorysim.part3.TdAStarSolver;
import com.factorysim.part3.TdDijkstraSolver;
import com.factorysim.part3.TdTspSolver;
import com.factorysim.part3.TramSchedule;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [M3-Week5] Final integration, stress, invariance, and regression tests for Member 3 (Part 3).
 */
public class Part3Week5Test {

    @Test
    void testEndToEndDemoSmallWithLiveIncidentsAndValidatorPass() {
        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                graph.getDepotNodeId()
        );
        assertFalse(trips.isEmpty(), "demo_small trips_sample.json should not be empty");

        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);
        engine.setRoutingMode(TdTspSolver.RoutingMode.TD_ASTAR);
        engine.setSequencerMode(TdTspSolver.SequencerMode.NN_TWO_OPT);
        StatsCounter stats = new StatsCounter();

        Trip firstTrip = trips.get(0);
        Route route = engine.planTrip(firstTrip, 0, stats);
        engine.dispatchVehicle(firstTrip, route, 0);

        // Step a few ticks, inject a live JAM and TRAM_SHIFT, then run to completion
        for (int t = 1; t <= 4; t++) {
            engine.stepVehicles(t);
        }

        int jamEdgeId = graph.getEdges().keySet().iterator().next();
        engine.applyEvent(new TrafficEvent(
                "WK5-JAM-1", TrafficEvent.TrafficEventType.JAM, jamEdgeId, null, 3.0, 4, 80
        ), 4, stats);

        if (!graph.getTramLines().isEmpty()) {
            String tramId = graph.getTramLines().get(0).lineId();
            engine.applyEvent(new TrafficEvent(
                    "WK5-TRAM-1", TrafficEvent.TrafficEventType.TRAM_SHIFT, -1, tramId, 4.0, 6, 120
            ), 6, stats);
        }

        int tick = 5;
        while (!engine.getActiveDispatches().isEmpty() && tick < 500) {
            engine.stepVehicles(tick++);
        }

        assertTrue(engine.getActiveDispatches().isEmpty(), "Vehicle should finish trip and return to depot");
        assertEquals(firstTrip.assignedOrders().size(), engine.getDeliveredOrders().size(),
                "All assigned orders must be delivered exactly once");

        Part3Validator validator = new Part3Validator();
        ValidationReport report = validator.verifyEngineState(engine, tick);
        assertTrue(report.isValid(), "Part3Validator violations: " + report.getViolations());
    }

    @Test
    void testTdAStarMatchesTdDijkstraUnderMultiJamStress() {
        CityGraph graph = Part3BenchmarkSuite.generateSyntheticCity(400, new Random(2026L));
        FifoCostModel costModel = new FifoCostModel(new TramSchedule(graph.getTramLines()));
        Random rng = new Random(42L);

        // Inject 25 overlapping jams
        for (int i = 0; i < 25; i++) {
            int eid = rng.nextInt(graph.getEdges().size());
            int start = rng.nextInt(60);
            costModel.addJam(new TrafficEvent(
                    "STRESS-JAM-" + i, TrafficEvent.TrafficEventType.JAM, eid, null,
                    1.5 + rng.nextDouble() * 3.0, start, start + 30 + rng.nextInt(40)
            ));
        }

        Part3Validator validator = new Part3Validator();
        ValidationReport fifo = validator.verifyFifo(graph, costModel, 200);
        assertTrue(fifo.isValid(), "FIFO invariant failed: " + fifo.getViolations());

        TdAStarSolver aStar = new TdAStarSolver();
        TdDijkstraSolver dijkstra = new TdDijkstraSolver();
        int maxNode = graph.getNodes().size();

        for (int q = 0; q < 15; q++) {
            int from = rng.nextInt(maxNode);
            int to = rng.nextInt(maxNode);
            int depart = rng.nextInt(80);
            StatsCounter aStats = new StatsCounter();
            StatsCounter dStats = new StatsCounter();

            RouteLeg aLeg = aStar.solve(graph, costModel, from, to, depart, aStats);
            RouteLeg dLeg = dijkstra.solve(graph, costModel, from, to, depart, dStats);

            assertEquals(dLeg.arriveTick(), aLeg.arriveTick(),
                    "TD-A* arrival must exactly match TD-Dijkstra for " + from + "->" + to + " @" + depart);
        }
    }

    @Test
    void testMidTripRoadClosureReplansWithoutTeleportation() {
        CityGraph graph = Part3BenchmarkSuite.generateSyntheticCity(200, new Random(99L));
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);
        List<Order> orders = List.of(
                new Order("WK5-O1", 0, 500, 45, 100.0, 3, 2, List.of()),
                new Order("WK5-O2", 0, 500, 90, 120.0, 3, 2, List.of()),
                new Order("WK5-O3", 0, 500, 130, 80.0, 2, 2, List.of())
        );
        Trip trip = new Trip("WK5-TRIP", new Vehicle("VAN-WK5", 20, 20, 0), orders, 0, 300.0, 8);
        StatsCounter stats = new StatsCounter();

        Route initial = engine.planTrip(trip, 0, stats);
        engine.dispatchVehicle(trip, initial, 0);
        engine.stepVehicles(1);

        // Close an edge on the initial route (not the edge currently being traversed if avoidable)
        int edgeToClose = -1;
        for (RouteLeg leg : initial.legs()) {
            List<Integer> path = leg.nodePath();
            if (path.size() >= 3) {
                int u = path.get(1);
                int v = path.get(2);
                for (CityEdge e : graph.outgoing(u)) {
                    if (e.getTo() == v) {
                        edgeToClose = e.getId();
                        break;
                    }
                }
                if (edgeToClose >= 0) break;
            }
        }
        assertTrue(edgeToClose >= 0, "Should find an upcoming edge on route to close");

        var replanReport = engine.applyEvent(new TrafficEvent(
                "WK5-CLOSE-1", TrafficEvent.TrafficEventType.CLOSURE, edgeToClose, null, 1.0, 1, 500
        ), 1, stats);
        assertTrue(replanReport.affectedVehicles() >= 1, "Active vehicle should be replanned");

        int tick = 2;
        while (!engine.getActiveDispatches().isEmpty() && tick < 500) {
            engine.stepVehicles(tick++);
        }

        assertEquals(3, engine.getDeliveredOrders().size(), "All 3 orders must still be delivered after detour");
        Part3Validator validator = new Part3Validator();
        ValidationReport report = validator.verifyEngineState(engine, tick);
        assertTrue(report.isValid(), "Post-closure validation failed: " + report.getViolations());
    }

    @Test
    void testVersionedCacheInvalidatesOnGraphVersionBump() {
        CityGraph graph = Part3BenchmarkSuite.generateSyntheticCity(200, new Random(7L));
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);
        StatsCounter stats = new StatsCounter();

        engine.planRoute(0, 50, 0, stats);
        long missesAfterFirst = stats.cacheMisses;
        engine.planRoute(0, 50, 0, stats);
        assertTrue(stats.cacheHits >= 1, "Identical query at same version must hit VersionedRouteCache");

        engine.applyEvent(new TrafficEvent(
                "WK5-VER", TrafficEvent.TrafficEventType.JAM, 1, null, 2.5, 0, 100
        ), 0, stats);
        engine.planRoute(0, 50, 0, stats);
        assertTrue(stats.cacheMisses > missesAfterFirst,
                "Cache must invalidate and recompute after graphEventVersion bumps");
    }
}