package com.factorysim;

import com.factorysim.core.clock.EventType;
import com.factorysim.core.clock.SimEvent;
import com.factorysim.core.engine.SimulationCoordinator;
import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Full 3-Stage End-to-End Integration & Edge-Case Test wiring REAL engines:
 *   Part 1 (InboundEngineImpl) -> Part 2 (FulfillmentEngineImpl) <-> Part 3 (CityRoutingEngineImpl)
 * through SimulationCoordinator with cargo batches, normal + rush orders, backorder recovery,
 * invalid/empty order edge cases, live aisle block, live traffic jam, and independent P1+P2+P3 validation.
 */
class EndToEndPipelineTest {

    @Test
    void fullThreeStagePipelineCompletesOrdersWithZeroValidatorViolations() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        CityGraph city = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        List<CargoBatch> batches = ScenarioLoader.loadCargoBatches("/scenarios/demo_small/catalog_and_cargo.csv");
        List<Part2FixtureLoader.LoadedOrder> orderRecords =
                Part2FixtureLoader.loadOrderRecords("/scenarios/demo_small/orders_sample.json");

        InboundEngineImpl part1 = new InboundEngineImpl(grid);
        FulfillmentEngineImpl part2 = new FulfillmentEngineImpl(part1, 3);
        part2.setCityGraph(city);
        CityRoutingEngineImpl part3 = new CityRoutingEngineImpl(city);

        List<Vehicle> fleet = List.of(
                new Vehicle("VAN-1", 25, 25, city.getDepotNodeId()),
                new Vehicle("VAN-2", 25, 25, city.getDepotNodeId())
        );
        SimulationCoordinator coord = new SimulationCoordinator(part1, part2, part3, fleet);

        for (CargoBatch b : batches) {
            coord.scheduleEvent(SimEvent.truckArrival(b.arrivalTick(), coord.getEventQueue().nextSequenceId(), b));
        }

        int scheduledOrders = Math.min(6, orderRecords.size());
        for (int i = 0; i < scheduledOrders; i++) {
            var rec = orderRecords.get(i);
            int arrive = Math.max(2, rec.order().getArrivalTick());
            coord.scheduleEvent(SimEvent.orderArrival(
                    arrive, coord.getEventQueue().nextSequenceId(), rec.order(), rec.rush()
            ));
        }

        coord.scheduleEvent(SimEvent.aisleBlocked(15, coord.getEventQueue().nextSequenceId(), new GridPos(7, 4)));
        coord.scheduleEvent(SimEvent.traffic(
                20, coord.getEventQueue().nextSequenceId(), EventType.TRAFFIC_JAM,
                new TrafficEvent("E2E-JAM-1", TrafficEvent.TrafficEventType.JAM, 104, null, 3.0, 20, 180)
        ));

        int maxTicks = 600;
        for (int t = 1; t <= maxTicks; t++) {
            SimulationCoordinator.TickSummary summary = coord.advanceOneTick();
            assertTrue(summary.v1().isValid(),
                    "Part 1 violation at tick " + t + ": " + summary.v1().getViolations());
            assertTrue(summary.v2().isValid(),
                    "Part 2 violation at tick " + t + ": " + summary.v2().getViolations());
            assertTrue(summary.v3().isValid(),
                    "Part 3 violation at tick " + t + ": " + summary.v3().getViolations());

            if (t > 35
                    && part3.getDeliveredOrders().size() >= scheduledOrders
                    && part3.getActiveDispatches().isEmpty()
                    && !part2.hasActiveWork()) {
                break;
            }
        }

        assertTrue(coord.getTotalCratesIn() >= 30, "All demo_small cargo batches must arrive");
        assertEquals(0, coord.getTotalCratesRejected(), "All demo_small crates must fit on shelves");
        assertFalse(part2.getBuiltTripsHistory().isEmpty(), "Part 2 must build at least one delivery trip");
        assertEquals(0, part2.getLastProposedRehandles(), "Proposed LIFO loader must achieve 0 rehandles");
        assertEquals(scheduledOrders, part3.getDeliveredOrders().size(),
                "All scheduled orders must flow end-to-end from Part 1 -> Part 2 -> Part 3 delivery");
        assertTrue(part3.getActiveDispatches().isEmpty(), "All vans must return to depot");
    }

    @Test
    void edgeCasesRejectInvalidOrdersAndAutoRecoverBackorderWhenNewCargoArrives() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        InboundEngineImpl part1 = new InboundEngineImpl(grid);
        FulfillmentEngineImpl part2 = new FulfillmentEngineImpl(part1, 2);
        StatsCounter stats = new StatsCounter();

        Order emptyOrder = new Order("ORD-EMPTY", 1, 50, 10, 10.0, 1, 1, List.of());
        part2.submitOrder(emptyOrder, 1);

        Order badQty = new Order("ORD-BADQTY", 1, 50, 10, 10.0, 1, 1, List.of(new OrderLine("SKU-A01", 0)));
        part2.submitOrder(badQty, 1);

        Order waiting = new Order("ORD-BACKORDER", 1, 80, 14, 90.0, 4, 3, List.of(new OrderLine("SKU-A01", 1)));
        part2.submitOrder(waiting, 1);

        part2.stepPickers(1, stats);
        assertEquals(Order.OrderState.REJECTED, emptyOrder.getState());
        assertEquals(Order.OrderState.REJECTED, badQty.getState());
        assertEquals(Order.OrderState.BACKORDERED, waiting.getState());
        assertEquals(1, part2.getIntakeQueue().backorderCount());

        CargoBatch restock = new CargoBatch("B-RESTOCK", "TRK-R", 2, List.of(
                new Crate("C-RESTOCK-1", "SKU-A01", 3, 9, 0, 5, 500, 2)
        ));
        part1.receive(restock, 2, stats);

        for (int t = 2; t <= 120; t++) {
            part2.stepPickers(t, stats);
            if (waiting.getState() == Order.OrderState.READY_FOR_DISPATCH) {
                break;
            }
        }
        assertEquals(0, part2.getIntakeQueue().backorderCount());
        assertEquals(Order.OrderState.READY_FOR_DISPATCH, waiting.getState());
    }
}
