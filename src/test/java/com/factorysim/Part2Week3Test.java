package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockCityStub;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.LifoCarLoader;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.Part2Validator;
import com.factorysim.part3.CityGraph;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [M2-3.1, M2-3.2, M2-3.3] Week-3 verification gate for Member 2:
 *  - Tick-by-tick picker movement (1 legal adjacent tile/tick, zero teleportation)
 *  - Physical pickup strictly before dock drop & READY_FOR_DISPATCH promotion
 *  - LifoCarLoader Proposed (0 rehandles) vs. Order-ID Baseline (>0 rehandles)
 *  - Full Part2Validator.verifyEngineState passing with 0 violations
 */
class Part2Week3Test {

    @Test
    void tickByTickPickingPromotesOrdersToReadyAndPassesFullValidator() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        CityGraph city = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        FulfillmentEngineImpl engine = new FulfillmentEngineImpl(inbound, 2);
        engine.setCityGraph(city);

        List<Order> sampleOrders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        for (int i = 0; i < 4; i++) {
            engine.submitOrder(sampleOrders.get(i), 1);
        }

        StatsCounter stats = new StatsCounter();
        int ticks = 0;
        while (ticks < 400) {
            ticks++;
            engine.stepPickers(ticks, stats);
            if (engine.getReadyOrders().size() == 4 && !engine.hasActiveWork()) {
                break;
            }
        }

        assertEquals(4, engine.getReadyOrders().size(), "All 4 orders must finish picking and reach dock");
        assertTrue(engine.getTotalPickerWalkSteps() > 0, "Pickers must physically walk to shelves");
        assertFalse(engine.getMoveHistory().isEmpty());

        // Handshake Step 1 -> Step 2 (standalone with MockCityStub)
        Vehicle van = new Vehicle("VAN-1", 30, 20, 0);
        List<Trip> trips = engine.buildTrips(engine.getReadyOrders(), List.of(van), stats);
        assertEquals(1, trips.size());

        // Reverse delivery sequence relative to Order IDs to verify LIFO beats Order-ID baseline
        List<Order> deliverySeq = new ArrayList<>(trips.get(0).assignedOrders());
        Collections.reverse(deliverySeq);
        Route route = new MockCityStub().planTrip(
                new Trip(trips.get(0).tripId(), van, deliverySeq, ticks, trips.get(0).totalValue(), trips.get(0).totalWeight()),
                ticks, stats
        );

        var loadReport = engine.loadCarLifo(trips.get(0), route, stats);
        assertEquals(0, loadReport.rehandlesCount(), "Proposed LIFO loader must achieve exactly 0 rehandles");

        ValidationReport val = new Part2Validator().verifyEngineState(engine);
        assertTrue(val.isValid(), () -> "Validator violations: " + val.getViolations());
    }

    @Test
    void lifoReverseLoaderAchievesZeroRehandlesWhileOrderIdBaselineSuffersRehandles() {
        List<Order> orders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json").subList(0, 5);
        // Simulate a city stop order that differs from alphabetical Order ID order
        List<Order> routeStopOrder = List.of(orders.get(2), orders.get(0), orders.get(4), orders.get(1), orders.get(3));

        LifoCarLoader loader = new LifoCarLoader();
        StatsCounter stats = new StatsCounter();
        LifoCarLoader.LoadingComparison cmp = loader.compareProposedVsBaseline(routeStopOrder, stats);

        assertEquals(0, cmp.proposedRehandles());
        assertTrue(cmp.baselineRehandles() > 0, "Order-ID loading must incur rehandles on non-ID route");
        assertEquals(cmp.baselineRehandles(), cmp.rehandlesSaved());
        assertEquals(routeStopOrder.get(0).getOrderId(), cmp.proposedTopToBottom().get(0).getOrderId());
    }
}
