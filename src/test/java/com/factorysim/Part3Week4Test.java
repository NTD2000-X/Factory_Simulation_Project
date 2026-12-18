package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.Part3BenchmarkSuite;
import com.factorysim.part3.TdTspSolver;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part3Week4Test {

    @Test
    void heldKarpExactMatchesOrBeatsTwoOptOnTimeDependentGraph() {
        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);

        engine.applyEvent(new TrafficEvent(
                "JAM-WK4", TrafficEvent.TrafficEventType.JAM, 104, null, 3.5, 0, 300
        ), 0, new StatsCounter());

        List<Order> orders = List.of(
                new Order("O1", 0, 500, 30, 100, 3, 2, List.of()),
                new Order("O2", 0, 500, 74, 100, 3, 2, List.of()),
                new Order("O3", 0, 500, 112, 100, 3, 2, List.of()),
                new Order("O4", 0, 500, 155, 100, 3, 2, List.of()),
                new Order("O5", 0, 500, 88, 100, 3, 2, List.of())
        );
        Trip trip = new Trip("T-HK", new Vehicle("V-HK", 30, 30, 0), orders, 0, 500.0, 15);

        engine.setSequencerMode(TdTspSolver.SequencerMode.NN_TWO_OPT);
        Route twoOptRoute = engine.planTrip(trip, 5, new StatsCounter());

        engine.setSequencerMode(TdTspSolver.SequencerMode.HELD_KARP_EXACT);
        Route heldKarpRoute = engine.planTrip(trip, 5, new StatsCounter());

        assertEquals(orders.size(), heldKarpRoute.orderedOrders().size());
        assertTrue(heldKarpRoute.totalTravelTicks() <= twoOptRoute.totalTravelTicks(),
                "Held-Karp (" + heldKarpRoute.totalTravelTicks() + ") must be <= 2-Opt (" + twoOptRoute.totalTravelTicks() + ")");
    }

    @Test
    void versionedRouteCacheHitsAndInvalidatesOnGraphEvent() {
        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(graph);

        StatsCounter s1 = new StatsCounter();
        engine.planRoute(0, 75, 10, s1);
        assertEquals(1, s1.cacheMisses);
        assertEquals(0, s1.cacheHits);

        StatsCounter s2 = new StatsCounter();
        engine.planRoute(0, 75, 10, s2);
        assertEquals(0, s2.cacheMisses);
        assertEquals(1, s2.cacheHits);

        // Bump graph version via traffic event -> cache must invalidate
        engine.applyEvent(new TrafficEvent(
                "JAM-CACHE", TrafficEvent.TrafficEventType.JAM, 4, null, 2.0, 0, 100
        ), 10, new StatsCounter());

        StatsCounter s3 = new StatsCounter();
        engine.planRoute(0, 75, 10, s3);
        assertEquals(1, s3.cacheMisses);
    }

    @Test
    void benchmarkSuiteProducesValidRows() {
        Part3BenchmarkSuite suite = new Part3BenchmarkSuite();
        List<Part3BenchmarkSuite.BenchmarkRow> rows = suite.runAll(42L, true);
        assertFalse(rows.isEmpty());
        for (Part3BenchmarkSuite.BenchmarkRow r : rows) {
            assertTrue(r.validatorPass(), "Validator failed for row: " + r.toCsvLine());
        }
    }
}