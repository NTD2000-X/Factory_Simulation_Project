package com.factorysim.part2;

import com.factorysim.core.contracts.FulfillmentEngine;
import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** [M2] Main Part 2 engine wiring intake, atomic reservation, picking, Knapsack trips, and LIFO loading. */
public class FulfillmentEngineImpl implements FulfillmentEngine {
    private final InboundEngine inbound;
    private final OrderIntakeQueue intakeQueue = new OrderIntakeQueue();
    private final TripBuilder tripBuilder = new TripBuilder();
    private final LifoCarLoader lifoLoader = new LifoCarLoader();
    private final List<Picker> pickers = new ArrayList<>();
    private final List<Order> readyOrders = new ArrayList<>();
    private int tripSeq = 1;

    public FulfillmentEngineImpl(InboundEngine inbound, int pickerCount) {
        this.inbound = inbound;
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        for (int i = 1; i <= pickerCount; i++) {
            pickers.add(new Picker("P" + i, dock, 5));
        }
    }

    @Override
    public Order.OrderState submitOrder(Order order, int currentTick) {
        intakeQueue.enqueue(order);
        return order.getState();
    }

    @Override
    public Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats) {
        // Week 1: enqueue into deadline Min-Heap; Week 4 [M2-4.2] adds live cheapest insertion
        return submitOrder(order, currentTick);
    }

    /** Processes all pending intake orders atomically against Part 1 stock. */
    public List<OrderIntakeQueue.ReservationOutcome> processPendingIntake() {
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        return intakeQueue.processAllPending(inbound, dock);
    }

    @Override
    public List<Order> stepPickers(int currentTick, StatsCounter stats) {
        processPendingIntake();
        // TODO [M2-2.1 / M2-3.1]: Assign reserved orders to pickers & advance 1 tile/tick along A*+2-Opt tours
        return Collections.emptyList();
    }

    @Override
    public void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats) {
        // TODO [M2-4.2]: Replan only remaining unpicked stops from each picker's current tile
    }

    @Override
    public boolean shouldDispatchTrips(int currentTick, List<Vehicle> availableCars) {
        return !readyOrders.isEmpty() && availableCars != null && !availableCars.isEmpty();
    }

    @Override
    public List<Order> getReadyOrders() {
        return Collections.unmodifiableList(readyOrders);
    }

    @Override
    public List<Trip> buildTrips(List<Order> ready, List<Vehicle> availableCars, StatsCounter stats) {
        List<Trip> trips = new ArrayList<>();
        List<Order> remaining = new ArrayList<>(ready);
        for (Vehicle car : availableCars) {
            if (remaining.isEmpty()) break;
            List<Order> chosen = tripBuilder.selectOrdersKnapsackDp(remaining, car.getWeightCap(), stats);
            if (!chosen.isEmpty()) {
                double val = chosen.stream().mapToDouble(Order::getPriorityValue).sum();
                int wt = chosen.stream().mapToInt(Order::getTotalWeight).sum();
                trips.add(new Trip("TRIP-" + (tripSeq++), car, chosen, 0, val, wt));
                remaining.removeAll(chosen);
                readyOrders.removeAll(chosen);
            }
        }
        return trips;
    }

    @Override
    public LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats) {
        lifoLoader.loadReverseStopOrder(trip.vehicle(), orderedRoute.orderedOrders());
        int rehandles = lifoLoader.simulateUnloadRehandles(trip.vehicle().getCargoStack(), orderedRoute.orderedOrders(), stats);
        return new LoadingReport(trip.tripId(), orderedRoute.orderedOrders().size(), rehandles);
    }

    @Override
    public List<Picker> getPickers() {
        return Collections.unmodifiableList(pickers);
    }

    public OrderIntakeQueue getIntakeQueue() {
        return intakeQueue;
    }
}
