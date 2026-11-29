package com.factorysim.core.stubs;

import com.factorysim.core.contracts.CityRoutingEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.Collections;
import java.util.List;

/** Lightweight stub allowing Member 2 to run LIFO stack loading standalone. */
public class MockCityStub implements CityRoutingEngine {
    @Override
    public RouteLeg planRoute(int fromNode, int toNode, int departTick, StatsCounter stats) {
        return new RouteLeg(fromNode, toNode, List.of(fromNode, toNode), departTick, departTick + 5, 0);
    }

    @Override
    public Route planTrip(Trip trip, int startTick, StatsCounter stats) {
        List<Order> ordered = trip.assignedOrders();
        List<Integer> stops = ordered.stream().map(Order::getDestNodeId).toList();
        return new Route(trip.tripId(), stops, ordered, Collections.emptyList(), stops.size() * 5, 0, 0);
    }

    @Override public void dispatchVehicle(Trip trip, Route route, int currentTick) {}
    @Override public ReplanReport applyEvent(TrafficEvent event, int currentTick, StatsCounter stats) { return new ReplanReport(event.eventId(), 0, 0.0); }
    @Override public List<Vehicle> stepVehicles(int currentTick) { return Collections.emptyList(); }
}
