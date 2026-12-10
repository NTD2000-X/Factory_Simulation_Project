package com.factorysim.part2;

import com.factorysim.core.contracts.FulfillmentEngine;
import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part3.CityGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M2] Main Part 2 engine wiring Week 1 (OrderIntakeQueue atomic reservations)
 * and Week 2 (WarehousePathfinder A*, SShapeBaseline, PickerAssigner,
 * PickTourSolver NN+2-Opt, TripBuilder Angular Sweep + 0/1 Knapsack DP) + LIFO Loader.
 */
public class FulfillmentEngineImpl implements FulfillmentEngine {
    private final InboundEngine inbound;
    private final OrderIntakeQueue intakeQueue = new OrderIntakeQueue();
    private final WarehousePathfinder pathfinder = new WarehousePathfinder();
    private final SShapeBaseline sShapeBaseline = new SShapeBaseline();
    private final PickerAssigner pickerAssigner = new PickerAssigner();
    private final PickTourSolver tourSolver = new PickTourSolver();
    private final TripBuilder tripBuilder = new TripBuilder();
    private final LifoCarLoader lifoLoader = new LifoCarLoader();

    private final List<Picker> pickers = new ArrayList<>();
    private final List<Order> readyOrders = new ArrayList<>();
    private final Map<String, PickTourSolver.TourPlan> activeTours = new HashMap<>();

    private CityGraph cityGraph;
    private boolean useKnapsackDp = true;

    public FulfillmentEngineImpl(InboundEngine inbound, int pickerCount) {
        this.inbound = inbound;
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        for (int i = 1; i <= pickerCount; i++) {
            pickers.add(new Picker("P" + i, dock, 5));
        }
    }

    public void setCityGraph(CityGraph cityGraph) {
        this.cityGraph = cityGraph;
    }

    public void setUseKnapsackDp(boolean useKnapsackDp) {
        this.useKnapsackDp = useKnapsackDp;
    }

    @Override
    public Order.OrderState submitOrder(Order order, int currentTick) {
        intakeQueue.enqueue(order);
        return order.getState();
    }

    @Override
    public Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats) {
        // Week 4 [M2-4.2] upgrades to live cheapest insertion on active picker tour
        return submitOrder(order, currentTick);
    }

    /** Processes all pending intake orders atomically against Part 1 stock. */
    public List<OrderIntakeQueue.ReservationOutcome> processPendingIntake() {
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        return intakeQueue.processAllPending(inbound, dock);
    }

    /**
     * Week 2 helper: assigns all newly reserved stock allocations to pickers using
     * Zone/Aisle Batching + Least-Loaded Greedy and plans each picker's A* + NN + 2-Opt tour.
     */
    public PickerAssigner.AssignmentResult assignAndPlanReservedPicks(StatsCounter stats) {
        List<StockAllocation> pendingAllocs = new ArrayList<>();
        for (Order o : intakeQueue.getReservedOrders()) {
            if (o.getState() == Order.OrderState.RESERVED) {
                pendingAllocs.addAll(intakeQueue.getReservedAllocations(o.getOrderId()));
                o.setState(Order.OrderState.PICKING);
            }
        }
        PickerAssigner.AssignmentResult result = pickerAssigner.assignZoneBatchedLeastLoaded(
                pickers, pendingAllocs, inbound.getWarehouseGrid()
        );
        for (Picker picker : pickers) {
            if (!picker.getRemainingStops().isEmpty()) {
                PickTourSolver.TourPlan plan = tourSolver.planPickerTour(
                        inbound.getWarehouseGrid(),
                        picker.getCurrentPos(),
                        picker.getRemainingStops(),
                        pathfinder,
                        stats
                );
                picker.getRemainingStops().clear();
                picker.getRemainingStops().addAll(plan.orderedStops());
                activeTours.put(picker.getPickerId(), plan);
            }
        }
        return result;
    }

    @Override
    public List<Order> stepPickers(int currentTick, StatsCounter stats) {
        processPendingIntake();
        assignAndPlanReservedPicks(stats);
        // TODO [M2-3.1]: Advance pickers 1 tile/tick along activeTours & promote completed orders to readyOrders
        return Collections.emptyList();
    }

    @Override
    public void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats) {
        inbound.getWarehouseGrid().blockAisle(cell);
        pathfinder.invalidateCache();
        // TODO [M2-4.2]: Incrementally replan activeTours starting strictly from each picker's currentPos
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
        TripBuilder.TripBuildResult result = tripBuilder.buildFleetTrips(
                ready, availableCars, cityGraph, useKnapsackDp, 0, stats
        );
        for (Trip t : result.trips()) {
            readyOrders.removeAll(t.assignedOrders());
        }
        return result.trips();
    }

    @Override
    public LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats) {
        lifoLoader.loadReverseStopOrder(trip.vehicle(), orderedRoute.orderedOrders());
        int rehandles = lifoLoader.simulateUnloadRehandles(
                trip.vehicle().getCargoStack(), orderedRoute.orderedOrders(), stats
        );
        return new LoadingReport(trip.tripId(), orderedRoute.orderedOrders().size(), rehandles);
    }

    @Override
    public List<Picker> getPickers() {
        return Collections.unmodifiableList(pickers);
    }

    public OrderIntakeQueue getIntakeQueue() { return intakeQueue; }
    public WarehousePathfinder getPathfinder() { return pathfinder; }
    public SShapeBaseline getSShapeBaseline() { return sShapeBaseline; }
    public PickerAssigner getPickerAssigner() { return pickerAssigner; }
    public PickTourSolver getTourSolver() { return tourSolver; }
    public TripBuilder getTripBuilder() { return tripBuilder; }
    public Map<String, PickTourSolver.TourPlan> getActiveTours() { return Collections.unmodifiableMap(activeTours); }
}
