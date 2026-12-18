package com.factorysim.core.engine;

import com.factorysim.core.clock.EventQueue;
import com.factorysim.core.clock.SimClock;
import com.factorysim.core.clock.SimEvent;
import com.factorysim.core.contracts.CityRoutingEngine;
import com.factorysim.core.contracts.FulfillmentEngine;
import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.io.TraceLogger;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part1.Part1Validator;
import com.factorysim.part2.Part2Validator;
import com.factorysim.part3.Part3Validator;

import java.util.ArrayList;
import java.util.List;

/**
 * [M1-3.3] Central deterministic simulation coordinator executing the 9-step tick pipeline:
 * 1. Drain scheduled events for tick t
 * 2. Dispatch events to Part 1 / Part 2 / Part 3
 * 3. Advance Part 2 pickers by 1 tile
 * 4. Handshake Step 1: Part 2 builds Trips -> Part 3 plans Routes
 * 5. Handshake Step 2: Part 2 loads Vehicles LIFO -> Part 3 dispatches Vehicles
 * 6. Advance Part 3 vehicles & return completed vans
 * 7. Run independent validators (P1, P2, P3)
 */
public class SimulationCoordinator {
    private final SimClock clock = new SimClock();
    private final EventQueue eventQueue = new EventQueue();
    private final TraceLogger traceLogger = new TraceLogger();

    private final InboundEngine part1;
    private final FulfillmentEngine part2;
    private final CityRoutingEngine part3;

    private final StatsCounter statsP1 = new StatsCounter();
    private final StatsCounter statsP2 = new StatsCounter();
    private final StatsCounter statsP3 = new StatsCounter();

    private final Part1Validator validatorP1 = new Part1Validator();
    private final Part2Validator validatorP2 = new Part2Validator();
    private final Part3Validator validatorP3 = new Part3Validator();

    private final List<Vehicle> freeVehicles = new ArrayList<>();
    private int totalCratesIn = 0;
    private int totalCratesRejected = 0;

    public SimulationCoordinator(InboundEngine part1, FulfillmentEngine part2, CityRoutingEngine part3) {
        this.part1 = part1;
        this.part2 = part2;
        this.part3 = part3;
    }

    public void addVehicle(Vehicle v) {
        freeVehicles.add(v);
    }

    public void scheduleEvent(SimEvent event) {
        eventQueue.schedule(event);
    }

    public EventQueue getEventQueue() {
        return eventQueue;
    }

    public SimClock getClock() {
        return clock;
    }

    public TraceLogger getTraceLogger() {
        return traceLogger;
    }

    public StatsCounter getStatsP1() { return statsP1; }
    public StatsCounter getStatsP2() { return statsP2; }
    public StatsCounter getStatsP3() { return statsP3; }

    public int getTotalCratesIn() { return totalCratesIn; }
    public int getTotalCratesRejected() { return totalCratesRejected; }

    public TickSummary advanceOneTick() {
        int t = clock.nextTick();
        List<SimEvent> due = eventQueue.pollAllAt(t);

        // STEP 1: Drain & route events
        for (SimEvent ev : due) {
            traceLogger.log(t, ev.type() + " seq=" + ev.sequenceId());
            switch (ev.type()) {
                case TRUCK_ARRIVAL -> {
                    if (ev.cargoBatch() != null) {
                        totalCratesIn += ev.cargoBatch().crates().size();
                        var rep = part1.receive(ev.cargoBatch(), t, statsP1);
                        totalCratesRejected += rep.rejectedCount();
                    }
                }
                case ORDER_ARRIVAL -> {
                    if (ev.order() != null) part2.submitOrder(ev.order(), t);
                }
                case RUSH_ORDER -> {
                    if (ev.order() != null) part2.submitRushOrder(ev.order(), t, statsP2);
                }
                case AISLE_BLOCKED -> {
                    if (ev.gridPos() != null) {
                        part1.onAisleBlocked(ev.gridPos());
                        part2.onAisleBlocked(ev.gridPos(), t, statsP2);
                    }
                }
                case TRAFFIC_JAM, ROAD_CLOSURE, TRAM_SHIFT -> {
                    if (ev.trafficEvent() != null) {
                        part3.applyEvent(ev.trafficEvent(), t, statsP3);
                    }
                }
            }
        }

        // STEP 2: Advance Part 2 pickers
        List<Order> newlyReady = part2.stepPickers(t, statsP2);

        // STEP 3: Two-step M2 <-> M3 handshake
        if (!freeVehicles.isEmpty() && part2.shouldDispatchTrips(t, freeVehicles)) {
            List<Trip> trips = part2.buildTrips(newlyReady, freeVehicles, statsP2);
            for (Trip trip : trips) {
                Route route = part3.planTrip(trip, t, statsP3);
                part2.loadCarLifo(trip, route, statsP2);
                part3.dispatchVehicle(trip, route, t);
                freeVehicles.remove(trip.vehicle());
            }
        }

        // STEP 4: Advance Part 3 vehicles
        List<Vehicle> returned = part3.stepVehicles(t);
        freeVehicles.addAll(returned);

        // STEP 5: Run independent validators
        ValidationReport v1 = validatorP1.verify(part1.getWarehouseGrid(), totalCratesIn, totalCratesRejected);
        ValidationReport v2 = validatorP2.verify();
        ValidationReport v3 = validatorP3.verify();

        return new TickSummary(t, due.size(), v1, v2, v3);
    }

    public record TickSummary(
            int tick,
            int eventsProcessed,
            ValidationReport v1,
            ValidationReport v2,
            ValidationReport v3
    ) {
        public boolean allValid() {
            return v1.isValid() && v2.isValid() && v3.isValid();
        }
    }
}
