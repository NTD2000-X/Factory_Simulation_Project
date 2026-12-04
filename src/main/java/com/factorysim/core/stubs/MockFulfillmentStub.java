package com.factorysim.core.stubs;

import com.factorysim.core.contracts.FulfillmentEngine;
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

/**
 * [M2-1.1] Standalone Fulfillment stub so Member 1 and Member 3 can compile,
 * integrate, and run standalone demos without waiting for full Part 2 logic.
 */
public class MockFulfillmentStub implements FulfillmentEngine {
    private final List<Order> submittedOrders = new ArrayList<>();
    private final List<Order> readyOrders = new ArrayList<>();
    private final List<Picker> pickers = new ArrayList<>();
    private int tripSeq = 1;

    public MockFulfillmentStub() {
        pickers.add(new Picker("P1-MOCK", new GridPos(14, 12), 5));
        pickers.add(new Picker("P2-MOCK", new GridPos(14, 12), 5));
    }

    @Override
    public Order.OrderState submitOrder(Order order, int currentTick) {
        order.setState(Order.OrderState.QUEUED);
        submittedOrders.add(order);
        return order.getState();
    }

    @Override
    public Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats) {
        order.setState(Order.OrderState.QUEUED);
        submittedOrders.add(0, order);
        return order.getState();
    }

    @Override
    public List<Order> stepPickers(int currentTick, StatsCounter stats) {
        if (submittedOrders.isEmpty()) {
            return Collections.emptyList();
        }
        List<Order> completedNow = new ArrayList<>(submittedOrders);
        submittedOrders.clear();
        for (Order o : completedNow) {
            o.setState(Order.OrderState.READY_FOR_DISPATCH);
            readyOrders.add(o);
        }
        return completedNow;
    }

    @Override
    public void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats) {
        // No-op in Week-1 mock stub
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
        List<Order> pool = new ArrayList<>(ready);

        for (Vehicle car : availableCars) {
            if (pool.isEmpty()) break;
            List<Order> assigned = new ArrayList<>();
            int usedWeight = 0;
            double totalValue = 0.0;

            for (Order o : new ArrayList<>(pool)) {
                if (usedWeight + o.getTotalWeight() <= car.getWeightCap()) {
                    assigned.add(o);
                    usedWeight += o.getTotalWeight();
                    totalValue += o.getPriorityValue();
                    pool.remove(o);
                }
            }

            if (!assigned.isEmpty()) {
                trips.add(new Trip("MOCK-TRIP-" + (tripSeq++), car, assigned, 0, totalValue, usedWeight));
                readyOrders.removeAll(assigned);
            }
        }
        return trips;
    }

    @Override
    public LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats) {
        List<Order> deliverySeq = orderedRoute.orderedOrders();
        trip.vehicle().getCargoStack().clear();
        for (int i = deliverySeq.size() - 1; i >= 0; i--) {
            Order o = deliverySeq.get(i);
            o.setState(Order.OrderState.LOADED);
            trip.vehicle().getCargoStack().push(o);
        }
        return new LoadingReport(trip.tripId(), deliverySeq.size(), 0);
    }

    @Override
    public List<Picker> getPickers() {
        return Collections.unmodifiableList(pickers);
    }
}
