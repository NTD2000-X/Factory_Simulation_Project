package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockCityStub;
import com.factorysim.core.stubs.MockFulfillmentStub;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.OrderIntakeQueue;
import com.factorysim.part2.Part2FixtureLoader;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * [M2-1.1 & M2-1.2] Week-1 verification gate for Member 2:
 *  - Fixture loading (orders_sample.json & trips_sample.json)
 *  - Deadline Min-Heap ordering
 *  - Atomic two-phase stock reservation (0 partial locks on shortage)
 *  - Backorder retry upon restock
 *  - MockFulfillmentStub standalone contract
 */
class Part2Week1Test {

    @Test
    void loadsDemoOrdersAndTripsFixturesWithinVehicleCapacity() {
        List<Part2FixtureLoader.LoadedOrder> records =
                Part2FixtureLoader.loadOrderRecords("/scenarios/demo_small/orders_sample.json");
        assertEquals(10, records.size());
        long rushCount = records.stream().filter(Part2FixtureLoader.LoadedOrder::rush).count();
        assertEquals(2, rushCount);

        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                0
        );
        assertEquals(2, trips.size());
        for (Trip t : trips) {
            assertFalse(t.assignedOrders().isEmpty());
            assertTrue(t.totalWeight() <= t.vehicle().getWeightCap(),
                    () -> t.tripId() + " exceeds weightCap: " + t.totalWeight() + " > " + t.vehicle().getWeightCap());
        }
    }

    @Test
    void intakeQueueOrdersDeterministicallyByDeadlineArrivalAndId() {
        OrderIntakeQueue iq = new OrderIntakeQueue();
        Order late = new Order("ORD-B", 1, 120, 10, 50.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));
        Order urgentLaterArrival = new Order("ORD-C", 8, 90, 11, 50.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));
        Order urgentEarlyArrival = new Order("ORD-A", 2, 90, 12, 50.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));
        Order urgentTieId = new Order("ORD-0", 2, 90, 13, 50.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));

        iq.enqueue(late);
        iq.enqueue(urgentLaterArrival);
        iq.enqueue(urgentEarlyArrival);
        iq.enqueue(urgentTieId);

        assertEquals("ORD-0", iq.pollNext().getOrderId());
        assertEquals("ORD-A", iq.pollNext().getOrderId());
        assertEquals("ORD-C", iq.pollNext().getOrderId());
        assertEquals("ORD-B", iq.pollNext().getOrderId());
    }

    @Test
    void partialStockShortageRoutesToBackorderWithZeroPartialLocks() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        inbound.clearStock();
        // Only SKU-A01 is in stock; SKU-B01 is missing!
        inbound.addStock("SKU-A01", "S-001", new GridPos(3, 2), "CRATE-1", 400);

        OrderIntakeQueue iq = new OrderIntakeQueue();
        Order failingOrder = new Order("ORD-FAIL", 1, 80, 14, 70.0, 6, 4, List.of(
                new OrderLine("SKU-A01", 1),
                new OrderLine("SKU-B01", 1)
        ));
        Order validNextOrder = new Order("ORD-OK", 2, 100, 15, 50.0, 4, 3, List.of(
                new OrderLine("SKU-A01", 1)
        ));

        iq.enqueue(failingOrder);
        iq.enqueue(validNextOrder);

        // Step 1: ORD-FAIL has earlier deadline -> popped first, must backorder with ZERO partial locks
        OrderIntakeQueue.ReservationOutcome first = iq.processNextOrder(inbound, grid.getDockPos());
        assertEquals(Order.OrderState.BACKORDERED, first.resultingState());
        assertEquals("SHORTAGE:SKU-B01", first.reason());
        assertEquals(0, inbound.getReservedCrateCount(), "Must not lock SKU-A01 on partial shortage");
        assertFalse(inbound.isCrateReserved("CRATE-1"));
        assertEquals(1, iq.backorderCount());

        // Step 2: ORD-OK must still be able to reserve the untouched CRATE-1
        OrderIntakeQueue.ReservationOutcome second = iq.processNextOrder(inbound, grid.getDockPos());
        assertEquals(Order.OrderState.RESERVED, second.resultingState());
        assertEquals(1, inbound.getReservedCrateCount());
        assertTrue(inbound.isCrateReserved("CRATE-1"));
    }

    @Test
    void competingOrdersAwardLastUnitToEarlierDeadlineAndBackorderSecond() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        inbound.clearStock();
        inbound.addStock("SKU-A01", "S-001", new GridPos(3, 2), "LAST-CRATE", 350);

        OrderIntakeQueue iq = new OrderIntakeQueue();
        Order laterDeadline = new Order("ORD-LATE", 1, 150, 20, 40.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));
        Order earlierDeadline = new Order("ORD-EARLY", 5, 95, 21, 80.0, 5, 3, List.of(new OrderLine("SKU-A01", 1)));
        iq.enqueue(laterDeadline);
        iq.enqueue(earlierDeadline);

        List<OrderIntakeQueue.ReservationOutcome> outcomes = iq.processAllPending(inbound, grid.getDockPos());
        assertEquals(2, outcomes.size());
        assertEquals("ORD-EARLY", outcomes.get(0).order().getOrderId());
        assertEquals(Order.OrderState.RESERVED, outcomes.get(0).resultingState());

        assertEquals("ORD-LATE", outcomes.get(1).order().getOrderId());
        assertEquals(Order.OrderState.BACKORDERED, outcomes.get(1).resultingState());
        assertEquals("SHORTAGE:SKU-A01", outcomes.get(1).reason());
        assertEquals(1, inbound.getReservedCrateCount());
    }

    @Test
    void backorderRetryReservesOrderAfterRestock() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inbound = new MockInboundStub(grid);
        inbound.clearStock();

        OrderIntakeQueue iq = new OrderIntakeQueue();
        Order o = new Order("ORD-WAIT", 1, 100, 30, 60.0, 5, 3, List.of(new OrderLine("SKU-C01", 1)));
        iq.enqueue(o);

        assertEquals(Order.OrderState.BACKORDERED, iq.processNextOrder(inbound, grid.getDockPos()).resultingState());
        assertEquals(1, iq.backorderCount());

        // Restock SKU-C01 and retry backorders
        inbound.addStock("SKU-C01", "S-007", new GridPos(3, 14), "NEW-CRATE", 500);
        List<OrderIntakeQueue.ReservationOutcome> retried = iq.retryBackorders(inbound, grid.getDockPos());

        assertEquals(1, retried.size());
        assertEquals(Order.OrderState.RESERVED, retried.get(0).resultingState());
        assertEquals(0, iq.backorderCount());
        assertEquals(1, iq.reservedCount());
    }

    @Test
    void mockFulfillmentStubSupportsStandaloneIntegrationForM1AndM3() {
        MockFulfillmentStub stub = new MockFulfillmentStub();
        MockCityStub cityStub = new MockCityStub();
        StatsCounter stats = new StatsCounter();

        List<Order> sampleOrders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        for (int i = 0; i < 3; i++) {
            stub.submitOrder(sampleOrders.get(i), i + 1);
        }
        assertEquals(3, stub.stepPickers(5, stats).size());

        Vehicle van = new Vehicle("VAN-MOCK", 30, 20, 0);
        assertTrue(stub.shouldDispatchTrips(5, List.of(van)));

        List<Trip> trips = stub.buildTrips(stub.getReadyOrders(), List.of(van), stats);
        assertEquals(1, trips.size());

        Route route = cityStub.planTrip(trips.get(0), 5, stats);
        var loadReport = stub.loadCarLifo(trips.get(0), route, stats);
        assertEquals(0, loadReport.rehandlesCount());
        assertEquals(route.orderedOrders().get(0).getOrderId(), van.getCargoStack().peek().getOrderId());
    }
}
