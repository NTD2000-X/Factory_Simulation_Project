package com.factorysim.core.engine;

import com.factorysim.core.clock.EventQueue;
import com.factorysim.core.clock.SimClock;
import com.factorysim.core.clock.SimEvent;
import com.factorysim.core.contracts.CityRoutingEngine;
import com.factorysim.core.contracts.FulfillmentEngine;
import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.io.TraceLogger;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayList;
import java.util.List;

/**
 * Central deterministic tick orchestrator wiring Part 1 -> Part 2 <-> Part 3.
 * Enforces the explicit 2-step M2 <-> M3 handshake:
 *   Step 1: Part 2 buildTrips() -> Part 3 planTrip()
 *   Step 2: Part 3 Route -> Part 2 loadCarLifo() -> Part 3 dispatchVehicle()
 */
public class SimulationCoordinator {
    private final SimClock clock = new SimClock();
    private final EventQueue eventQueue = new EventQueue();
    private final TraceLogger traceLogger = new TraceLogger();

    private final InboundEngine part1;
    private final FulfillmentEngine part2;
    private final CityRoutingEngine part3;
    private final List<Vehicle> freeVehicles = new ArrayList<>();

    private final StatsCounter statsP1 = new StatsCounter();
    private final StatsCounter statsP2 = new StatsCounter();
    private final StatsCounter statsP3 = new StatsCounter();

    public SimulationCoordinator(InboundEngine part1, FulfillmentEngine part2, CityRoutingEngine part3,
                                 List<Vehicle> initialFleet) {
        this.part1 = part1;
        this.part2 = part2;
        this.part3 = part3;
        this.freeVehicles.addAll(initialFleet);
    }

    public void advanceOneTick() {
        int t = clock.nextTick();

        // 1. Drain due events deterministically
        for (SimEvent ev : eventQueue.pollAllAt(t)) {
            traceLogger.record(t, ev);
            switch (ev.type()) {
                case TRUCK_ARRIVAL -> part1.receive(ev.cargoBatch(), t, statsP1);
                case ORDER_ARRIVAL -> part2.submitOrder(ev.order(), t);
                case RUSH_ORDER -> part2.submitRushOrder(ev.order(), t, statsP2);
                case AISLE_BLOCKED -> {
                    part1.onAisleBlocked(ev.gridPos());
                    part2.onAisleBlocked(ev.gridPos(), t, statsP2);
                }
                case TRAFFIC_JAM, ROAD_CLOSURE, ROAD_REOPEN, TRAM_SHIFT ->
                        part3.applyEvent(ev.trafficEvent(), t, statsP3);
            }
        }

        // 2. Step warehouse pickers
        part2.stepPickers(t, statsP2);

        // 3. Explicit 2-step M2 <-> M3 Handshake
        if (part2.shouldDispatchTrips(t, freeVehicles)) {
            List<Trip> trips = part2.buildTrips(part2.getReadyOrders(), freeVehicles, statsP2);
            for (Trip trip : trips) {
                Route route = part3.planTrip(trip, t, statsP3);
                part2.loadCarLifo(trip, route, statsP2);
                part3.dispatchVehicle(trip, route, t);
                freeVehicles.remove(trip.vehicle());
            }
        }

        // 4. Advance city delivery vans & reclaim returned vehicles
        freeVehicles.addAll(part3.stepVehicles(t));
    }

    public SimClock getClock() { return clock; }
    public EventQueue getEventQueue() { return eventQueue; }
    public TraceLogger getTraceLogger() { return traceLogger; }
    public StatsCounter getStatsP1() { return statsP1; }
    public StatsCounter getStatsP2() { return statsP2; }
    public StatsCounter getStatsP3() { return statsP3; }
}
