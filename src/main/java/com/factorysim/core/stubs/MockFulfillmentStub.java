package com.factorysim.core.stubs;

import com.factorysim.core.contracts.FulfillmentEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.Collections;
import java.util.List;

/** Lightweight stub allowing Member 1 & Member 3 to test without Part 2. */
public class MockFulfillmentStub implements FulfillmentEngine {
    @Override public Order.OrderState submitOrder(Order order, int currentTick) { return Order.OrderState.QUEUED; }
    @Override public Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats) { return Order.OrderState.QUEUED; }
    @Override public List<Order> stepPickers(int currentTick, StatsCounter stats) { return Collections.emptyList(); }
    @Override public void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats) {}
    @Override public boolean shouldDispatchTrips(int currentTick, List<Vehicle> availableCars) { return false; }
    @Override public List<Order> getReadyOrders() { return Collections.emptyList(); }
    @Override public List<Trip> buildTrips(List<Order> readyOrders, List<Vehicle> availableCars, StatsCounter stats) { return Collections.emptyList(); }
    @Override public LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats) { return new LoadingReport(trip.tripId(), trip.assignedOrders().size(), 0); }
    @Override public List<Picker> getPickers() { return Collections.emptyList(); }
}
