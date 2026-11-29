package com.factorysim.core.contracts;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.List;

/** Frozen Week-1 Contract — Part 3 (Member 3). */
public interface CityRoutingEngine {
    record ReplanReport(String eventId, int affectedVehicles, double replanLatencyMs) {}

    RouteLeg planRoute(int fromNode, int toNode, int departTick, StatsCounter stats);
    Route planTrip(Trip trip, int startTick, StatsCounter stats); // Step 1 handshake
    void dispatchVehicle(Trip trip, Route route, int currentTick);
    ReplanReport applyEvent(TrafficEvent event, int currentTick, StatsCounter stats);
    List<Vehicle> stepVehicles(int currentTick);
}
