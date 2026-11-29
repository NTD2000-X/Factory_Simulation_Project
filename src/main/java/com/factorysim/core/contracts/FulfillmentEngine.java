package com.factorysim.core.contracts;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.List;

/** Frozen Week-1 Contract — Part 2 (Member 2). */
public interface FulfillmentEngine {
    record LoadingReport(String tripId, int loadedOrders, int rehandlesCount) {}

    Order.OrderState submitOrder(Order order, int currentTick);
    Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats);
    List<Order> stepPickers(int currentTick, StatsCounter stats);
    void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats);
    boolean shouldDispatchTrips(int currentTick, List<Vehicle> availableCars);
    List<Order> getReadyOrders();
    List<Trip> buildTrips(List<Order> readyOrders, List<Vehicle> availableCars, StatsCounter stats);
    LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats); // Step 2 handshake
    List<Picker> getPickers();
}
