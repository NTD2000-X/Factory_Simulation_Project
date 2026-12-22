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
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part3.CityGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M2-3.1 / M2-4.2] Complete Part 2 Fulfillment Engine:
 *  - Atomic OrderIntakeQueue (deadline Min-Heap + BackorderQueue)
 *  - Tick-by-tick multi-picker execution (1 adjacent walkable tile/tick, zero teleportation)
 *  - Zone Batching + A* + NN + 2-Opt (Proposed) vs. Round-Robin + S-Shape (Baseline)
 *  - Live Rush Order Cheapest Insertion (M2-4.2)
 *  - Live Blocked-Aisle Incremental Replanning preserving completed picks (M2-4.2)
 *  - Angular Sweep + 0/1 Knapsack DP (1D & Dual Weight+Volume 2D) + LIFO Stack Car Loader
 */
public class FulfillmentEngineImpl implements FulfillmentEngine {
    public record PickerMove(int tick, String pickerId, GridPos from, GridPos to) {}

    private static final class PickerRuntime {
        List<GridPos> activePath = new ArrayList<>();
        List<GridPos> previousPlannedPath = new ArrayList<>();
        final List<GridPos> walkedHistory = new ArrayList<>();
        final List<StockAllocation> carriedAtHand = new ArrayList<>();
        int pathCursor = 0;
        int idleTicks = 0;
    }

    private final InboundEngine inbound;
    private final OrderIntakeQueue intakeQueue = new OrderIntakeQueue();
    private final WarehousePathfinder pathfinder = new WarehousePathfinder();
    private final SShapeBaseline sShapeBaseline = new SShapeBaseline();
    private final PickerAssigner pickerAssigner = new PickerAssigner();
    private final PickTourSolver tourSolver = new PickTourSolver();
    private final TripBuilder tripBuilder = new TripBuilder();
    private final LifoCarLoader lifoLoader = new LifoCarLoader();

    private final List<Picker> pickers = new ArrayList<>();
    private final Map<String, PickerRuntime> runtimes = new LinkedHashMap<>();
    private final List<StockAllocation> unassignedReservedPicks = new ArrayList<>();
    private final List<Order> readyOrders = new ArrayList<>();
    private final Map<String, PickTourSolver.TourPlan> activeTours = new HashMap<>();

    // Independent validator audit trails
    private final Map<String, Order> trackedOrdersById = new LinkedHashMap<>();
    private final Map<String, String> crateToOrderId = new HashMap<>();
    private final Map<String, Set<String>> pendingDockDropCratesByOrder = new HashMap<>();
    private final Map<String, Integer> pickTickByCrate = new HashMap<>();
    private final Map<String, Integer> dockDropTickByCrate = new HashMap<>();
    private final List<PickerMove> moveHistory = new ArrayList<>();
    private final List<Trip> builtTripsHistory = new ArrayList<>();
    private final List<Vehicle> loadedVehicles = new ArrayList<>();

    private CityGraph cityGraph;
    private boolean useProposedPickerMode = true;
    private boolean useKnapsackDp = true;
    private boolean useDualCapacity = false;
    private boolean useLifoLoader = true;

    private int currentSimTick = 0;
    private int lastActiveTick = 0;
    private double lastReplanLatencyMs = 0.0;
    private int lastProposedRehandles = 0;
    private LifoCarLoader.LoadingComparison lastLifoComparison;

    public FulfillmentEngineImpl(InboundEngine inbound, int pickerCount) {
        this.inbound = inbound;
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        for (int i = 1; i <= pickerCount; i++) {
            String pid = "P" + i;
            Picker p = new Picker(pid, dock, 5);
            pickers.add(p);
            PickerRuntime rt = new PickerRuntime();
            rt.walkedHistory.add(dock);
            runtimes.put(pid, rt);
        }
    }

    public void setCityGraph(CityGraph cityGraph) { this.cityGraph = cityGraph; }
    public void setUseProposedPickerMode(boolean proposed) { this.useProposedPickerMode = proposed; }
    public boolean isUseProposedPickerMode() { return useProposedPickerMode; }
    public void setUseKnapsackDp(boolean useKnapsackDp) { this.useKnapsackDp = useKnapsackDp; }
    public boolean isUseKnapsackDp() { return useKnapsackDp; }
    public void setUseDualCapacity(boolean useDualCapacity) { this.useDualCapacity = useDualCapacity; }
    public boolean isUseDualCapacity() { return useDualCapacity; }
    public void setUseLifoLoader(boolean useLifoLoader) { this.useLifoLoader = useLifoLoader; }
    public boolean isUseLifoLoader() { return useLifoLoader; }

    @Override
    public Order.OrderState submitOrder(Order order, int currentTick) {
        trackedOrdersById.put(order.getOrderId(), order);
        intakeQueue.enqueue(order);
        return order.getState();
    }

    /**
     * [M2-4.2] Rush Order Cheapest Insertion:
     * Reserves stock atomically immediately. If an active picker has spare carry capacity,
     * inserts the rush stops into the picker & tour index minimizing delta distance, then
     * smoothly rebuilds its remaining path from currentPos (zero teleportation).
     */
    @Override
    public Order.OrderState submitRushOrder(Order order, int currentTick, StatsCounter stats) {
        long t0 = System.nanoTime();
        trackedOrdersById.put(order.getOrderId(), order);
        WarehouseGrid grid = inbound.getWarehouseGrid();
        GridPos dock = grid.getDockPos();

        OrderIntakeQueue.ReservationOutcome outcome = intakeQueue.tryReserveAtomically(order, inbound, dock);
        if (outcome.resultingState() != Order.OrderState.RESERVED) {
            return outcome.resultingState();
        }

        registerReservedOrder(order, outcome.allocations());
        List<StockAllocation> rushAllocs = outcome.allocations();

        // Try cheapest insertion into any picker with enough spare capacity
        Picker bestPicker = null;
        int bestDelta = Integer.MAX_VALUE;
        int bestFirstInsertIdx = 0;

        for (Picker picker : pickers) {
            int activeLoad = picker.getCurrentLoad() + picker.getRemainingStops().size();
            if (activeLoad + rushAllocs.size() > picker.getCarryCap()) {
                continue;
            }
            // Evaluate inserting rushAllocs sequentially via cheapest insertion on a working copy
            List<StockAllocation> trialStops = new ArrayList<>(picker.getRemainingStops());
            int totalDelta = 0;
            int firstIdx = 0;
            boolean feasible = true;
            for (int r = 0; r < rushAllocs.size(); r++) {
                PickTourSolver.CheapestInsertionResult ins = tourSolver.findCheapestInsertion(
                        grid, picker.getCurrentPos(), dock, trialStops, rushAllocs.get(r).accessTile(), pathfinder, stats
                );
                if (ins.deltaSteps() == Integer.MAX_VALUE) {
                    feasible = false;
                    break;
                }
                if (r == 0) firstIdx = ins.insertIndex();
                totalDelta += ins.deltaSteps();
                trialStops.add(ins.insertIndex(), rushAllocs.get(r));
            }
            if (feasible && totalDelta < bestDelta) {
                bestDelta = totalDelta;
                bestPicker = picker;
                bestFirstInsertIdx = firstIdx;
            }
        }

        if (bestPicker != null) {
            PickerRuntime rt = runtimes.get(bestPicker.getPickerId());
            if (!rt.activePath.isEmpty()) {
                rt.previousPlannedPath = new ArrayList<>(rt.activePath);
            }
            List<StockAllocation> updatedStops = new ArrayList<>(bestPicker.getRemainingStops());
            for (int r = 0; r < rushAllocs.size(); r++) {
                PickTourSolver.CheapestInsertionResult ins = (r == 0)
                        ? new PickTourSolver.CheapestInsertionResult(bestFirstInsertIdx, 0)
                        : tourSolver.findCheapestInsertion(grid, bestPicker.getCurrentPos(), dock, updatedStops, rushAllocs.get(r).accessTile(), pathfinder, stats);
                updatedStops.add(Math.min(ins.insertIndex(), updatedStops.size()), rushAllocs.get(r));
            }
            bestPicker.getRemainingStops().clear();
            bestPicker.getRemainingStops().addAll(updatedStops);

            PickTourSolver.TourPlan plan = tourSolver.buildFixedOrderPlanToDock(
                    grid, bestPicker.getCurrentPos(), dock, bestPicker.getRemainingStops(), pathfinder, stats
            );
            installTourPlan(bestPicker, plan);
            order.setState(Order.OrderState.PICKING);
        } else {
            // All pickers full: prepend to unassignedReservedPicks so next free picker grabs rush first
            unassignedReservedPicks.addAll(0, rushAllocs);
            order.setState(Order.OrderState.PICKING);
        }

        lastReplanLatencyMs = (System.nanoTime() - t0) / 1_000_000.0;
        if (stats != null) {
            stats.recordLatencyMs(lastReplanLatencyMs);
        }
        return order.getState();
    }

    /** Processes all pending intake orders atomically against Part 1 stock. */
    public List<OrderIntakeQueue.ReservationOutcome> processPendingIntake() {
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        List<OrderIntakeQueue.ReservationOutcome> outcomes = intakeQueue.processAllPending(inbound, dock);
        for (OrderIntakeQueue.ReservationOutcome out : outcomes) {
            if (out.resultingState() == Order.OrderState.RESERVED) {
                registerReservedOrder(out.order(), out.allocations());
            }
        }
        return outcomes;
    }

    /**
     * Assigns newly reserved & unassigned picks to pickers with spare capacity and
     * plans each newly assigned picker's route (A*+NN+2-Opt or S-Shape baseline).
     */
    public PickerAssigner.AssignmentResult assignAndPlanReservedPicks(StatsCounter stats) {
        WarehouseGrid grid = inbound.getWarehouseGrid();
        GridPos dock = grid.getDockPos();

        for (Order o : intakeQueue.getReservedOrders()) {
            if (o.getState() == Order.OrderState.RESERVED) {
                List<StockAllocation> allocs = intakeQueue.getReservedAllocations(o.getOrderId());
                registerReservedOrder(o, allocs);
                unassignedReservedPicks.addAll(allocs);
                o.setState(Order.OrderState.PICKING);
            }
        }

        if (unassignedReservedPicks.isEmpty()) {
            return new PickerAssigner.AssignmentResult(Map.of(), List.of());
        }

        // Only assign to pickers currently at the dock or with spare capacity
        List<StockAllocation> pool = new ArrayList<>(unassignedReservedPicks);
        unassignedReservedPicks.clear();

        PickerAssigner.AssignmentResult result = useProposedPickerMode
                ? pickerAssigner.assignZoneBatchedLeastLoaded(pickers, pool, grid)
                : pickerAssigner.assignRoundRobinFifo(pickers, pool);

        unassignedReservedPicks.addAll(result.unassigned());

        for (Picker picker : pickers) {
            List<StockAllocation> newlyAssigned = result.assignedByPicker().getOrDefault(picker.getPickerId(), List.of());
            if (!newlyAssigned.isEmpty()) {
                planTourForPicker(picker, grid, dock, stats);
            }
        }
        return result;
    }

    /**
     * [M2-3.1] Advances the warehouse simulation by 1 tick:
     *  1. Reserves queued orders & assigns spare pickers
     *  2. Moves each active picker at most 1 legal adjacent walkable tile
     *  3. Picks items on arrival at shelf access tiles & unloads at dock -> promotes readyOrders
     */
    @Override
    public List<Order> stepPickers(int currentTick, StatsCounter stats) {
        this.currentSimTick = currentTick;
        WarehouseGrid grid = inbound.getWarehouseGrid();
        GridPos dock = grid.getDockPos();

        if (intakeQueue.backorderCount() > 0) {
            for (OrderIntakeQueue.ReservationOutcome out : intakeQueue.retryBackorders(inbound, dock)) {
                if (out.resultingState() == Order.OrderState.RESERVED) {
                    registerReservedOrder(out.order(), out.allocations());
                }
            }
        }
        processPendingIntake();
        assignAndPlanReservedPicks(stats);

        List<Order> newlyReady = new ArrayList<>();

        for (Picker picker : pickers) {
            PickerRuntime rt = runtimes.get(picker.getPickerId());

            // Collect any stops already at currentPos (e.g., multiple picks sharing an access tile)
            collectStopsAtCurrentPos(picker, rt, currentTick);

            // If picker has finished all stops and is carrying items away from dock, ensure return path exists
            if (picker.getRemainingStops().isEmpty()
                    && !rt.carriedAtHand.isEmpty()
                    && !picker.getCurrentPos().equals(dock)
                    && (rt.activePath.isEmpty() || rt.pathCursor + 1 >= rt.activePath.size())) {
                PickTourSolver.TourPlan returnPlan = tourSolver.planRemainingTourToDock(
                        grid, picker.getCurrentPos(), dock, List.of(), pathfinder, stats
                );
                installTourPlan(picker, returnPlan);
            }

            // Advance 1 adjacent walkable tile along activePath
            if (!rt.activePath.isEmpty() && rt.pathCursor + 1 < rt.activePath.size()) {
                GridPos prevPos = picker.getCurrentPos();
                GridPos nextPos = rt.activePath.get(rt.pathCursor + 1);

                // Safety check: if tile became blocked unexpectedly, replan cleanly from currentPos
                if (!grid.isWalkable(nextPos) || prevPos.manhattanTo(nextPos) != 1) {
                    replanSinglePickerFromCurrentPos(picker, grid, dock, stats);
                    if (!rt.activePath.isEmpty() && rt.pathCursor + 1 < rt.activePath.size()) {
                        nextPos = rt.activePath.get(rt.pathCursor + 1);
                    } else {
                        nextPos = null;
                    }
                }

                if (nextPos != null && grid.isWalkable(nextPos) && prevPos.manhattanTo(nextPos) == 1) {
                    picker.setCurrentPos(nextPos);
                    picker.incrementWalkSteps(1);
                    rt.pathCursor++;
                    rt.walkedHistory.add(nextPos);
                    moveHistory.add(new PickerMove(currentTick, picker.getPickerId(), prevPos, nextPos));
                    lastActiveTick = Math.max(lastActiveTick, currentTick);
                }
            } else {
                rt.idleTicks++;
            }

            // Pick items at newly reached tile
            collectStopsAtCurrentPos(picker, rt, currentTick);

            // Drop carried items upon returning to dock with all stops completed
            if (picker.getCurrentPos().equals(dock)
                    && picker.getRemainingStops().isEmpty()
                    && !rt.carriedAtHand.isEmpty()) {
                for (StockAllocation picked : rt.carriedAtHand) {
                    dockDropTickByCrate.put(picked.crateId(), currentTick);
                    String oid = crateToOrderId.get(picked.crateId());
                    if (oid != null) {
                        Set<String> stillPending = pendingDockDropCratesByOrder.get(oid);
                        if (stillPending != null) {
                            stillPending.remove(picked.crateId());
                            if (stillPending.isEmpty()) {
                                Order completedOrder = trackedOrdersById.get(oid);
                                if (completedOrder != null && completedOrder.getState() == Order.OrderState.PICKING) {
                                    completedOrder.setState(Order.OrderState.READY_FOR_DISPATCH);
                                    readyOrders.add(completedOrder);
                                    newlyReady.add(completedOrder);
                                }
                            }
                        }
                    }
                }
                rt.carriedAtHand.clear();
                picker.setCurrentLoad(0);
                rt.activePath.clear();
                rt.pathCursor = 0;
                activeTours.remove(picker.getPickerId());
            }
        }

        // Immediately assign any newly freed dock pickers if unassigned picks remain
        if (!unassignedReservedPicks.isEmpty()) {
            assignAndPlanReservedPicks(stats);
        }

        return newlyReady;
    }

    /**
     * [M2-4.2] Live Blocked-Aisle Incremental Replanning:
     * Freezes completed picks, invalidates A* distance cache, and replans ONLY remaining
     * unpicked stops + return-to-dock strictly from each picker's currentPos (zero teleportation).
     */
    @Override
    public void onAisleBlocked(GridPos cell, int currentTick, StatsCounter stats) {
        WarehouseGrid grid = inbound.getWarehouseGrid();
        GridPos dock = grid.getDockPos();
        if (cell == null || cell.equals(dock)) return;

        // Never wall over a tile currently occupied by a picker
        for (Picker p : pickers) {
            if (p.getCurrentPos().equals(cell)) {
                return;
            }
        }

        long t0 = System.nanoTime();
        grid.blockAisle(cell);
        pathfinder.invalidateCache();

        for (Picker picker : pickers) {
            PickerRuntime rt = runtimes.get(picker.getPickerId());
            boolean hasWork = !picker.getRemainingStops().isEmpty()
                    || !rt.carriedAtHand.isEmpty()
                    || !picker.getCurrentPos().equals(dock);
            if (!hasWork) continue;

            // Replan if the blocked cell lies on the remaining planned path (or anytime active)
            if (rt.activePath.isEmpty() || rt.activePath.subList(Math.min(rt.pathCursor, rt.activePath.size()), rt.activePath.size()).contains(cell)) {
                replanSinglePickerFromCurrentPos(picker, grid, dock, stats);
            }
        }

        lastReplanLatencyMs = (System.nanoTime() - t0) / 1_000_000.0;
        if (stats != null) {
            stats.recordLatencyMs(lastReplanLatencyMs);
        }
    }

    /** Reopens a previously blocked non-wall aisle and replans active pickers smoothly from currentPos. */
    public void unblockAisle(GridPos cell, int currentTick, StatsCounter stats) {
        WarehouseGrid grid = inbound.getWarehouseGrid();
        GridPos dock = grid.getDockPos();
        if (cell == null || grid.isWall(cell)) return;
        long t0 = System.nanoTime();
        grid.unblockAisle(cell);
        pathfinder.invalidateCache();
        for (Picker picker : pickers) {
            PickerRuntime rt = runtimes.get(picker.getPickerId());
            boolean hasWork = !picker.getRemainingStops().isEmpty()
                    || !rt.carriedAtHand.isEmpty()
                    || !picker.getCurrentPos().equals(dock);
            if (hasWork) {
                replanSinglePickerFromCurrentPos(picker, grid, dock, stats);
            }
        }
        lastReplanLatencyMs = (System.nanoTime() - t0) / 1_000_000.0;
        if (stats != null) stats.recordLatencyMs(lastReplanLatencyMs);
    }

    /** Returns true if at least one picker can make legal walkable progress (false when completely boxed in). */
    public boolean hasMovableActiveWork() {
        if (!hasActiveWork()) return false;
        WarehouseGrid grid = inbound.getWarehouseGrid();
        for (Picker p : pickers) {
            PickerRuntime rt = runtimes.get(p.getPickerId());
            if (!rt.activePath.isEmpty() && rt.pathCursor + 1 < rt.activePath.size()) {
                GridPos nextPos = rt.activePath.get(rt.pathCursor + 1);
                if (grid.isWalkable(nextPos)) return true;
            }
        }
        return !intakeQueue.isEmpty();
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
        TripBuilder.TripBuildResult result = useDualCapacity
                ? tripBuilder.buildFleetTripsDualCapacity(ready, availableCars, cityGraph, useKnapsackDp, Math.max(currentSimTick, lastActiveTick), stats)
                : tripBuilder.buildFleetTrips(ready, availableCars, cityGraph, useKnapsackDp, Math.max(currentSimTick, lastActiveTick), stats);

        for (Trip t : result.trips()) {
            readyOrders.removeAll(t.assignedOrders());
            builtTripsHistory.add(t);
        }
        return result.trips();
    }

    @Override
    public LoadingReport loadCarLifo(Trip trip, Route orderedRoute, StatsCounter stats) {
        List<Order> deliverySeq = orderedRoute.orderedOrders();
        lastLifoComparison = lifoLoader.compareProposedVsBaseline(deliverySeq, null);

        int rehandles;
        if (useLifoLoader) {
            lifoLoader.loadReverseStopOrder(trip.vehicle(), deliverySeq);
            rehandles = lifoLoader.simulateUnloadRehandles(trip.vehicle().getCargoStack(), deliverySeq, stats);
            lastProposedRehandles = rehandles;
        } else {
            lifoLoader.loadByOrderIdBaseline(trip.vehicle(), deliverySeq);
            rehandles = lifoLoader.simulateUnloadRehandles(trip.vehicle().getCargoStack(), deliverySeq, stats);
        }

        if (!loadedVehicles.contains(trip.vehicle())) {
            loadedVehicles.add(trip.vehicle());
        }
        return new LoadingReport(trip.tripId(), deliverySeq.size(), rehandles);
    }

    @Override
    public List<Picker> getPickers() {
        return Collections.unmodifiableList(pickers);
    }

    // ---- Internal helpers ----

    private void registerReservedOrder(Order order, List<StockAllocation> allocs) {
        trackedOrdersById.put(order.getOrderId(), order);
        Set<String> pending = pendingDockDropCratesByOrder.computeIfAbsent(order.getOrderId(), k -> new HashSet<>());
        for (StockAllocation a : allocs) {
            crateToOrderId.put(a.crateId(), order.getOrderId());
            pending.add(a.crateId());
        }
    }

    private void collectStopsAtCurrentPos(Picker picker, PickerRuntime rt, int currentTick) {
        Iterator<StockAllocation> it = picker.getRemainingStops().iterator();
        while (it.hasNext()) {
            StockAllocation stop = it.next();
            if (stop.accessTile().equals(picker.getCurrentPos())) {
                it.remove();
                picker.getCompletedPicks().add(stop);
                rt.carriedAtHand.add(stop);
                picker.setCurrentLoad(rt.carriedAtHand.size());
                pickTickByCrate.put(stop.crateId(), currentTick);
            }
        }
    }

    private void planTourForPicker(Picker picker, WarehouseGrid grid, GridPos dock, StatsCounter stats) {
        if (useProposedPickerMode) {
            PickTourSolver.TourPlan plan = tourSolver.planRemainingTourToDock(
                    grid, picker.getCurrentPos(), dock, picker.getRemainingStops(), pathfinder, stats
            );
            picker.getRemainingStops().clear();
            picker.getRemainingStops().addAll(plan.orderedStops());
            installTourPlan(picker, plan);
        } else {
            List<GridPos> pickTiles = new ArrayList<>();
            for (StockAllocation s : picker.getRemainingStops()) {
                pickTiles.add(s.accessTile());
            }
            SShapeBaseline.SShapeResult ss = sShapeBaseline.evaluateSShapeTour(grid, picker.getCurrentPos(), pickTiles, pathfinder, stats);
            PickTourSolver.TourPlan plan = new PickTourSolver.TourPlan(
                    List.copyOf(picker.getRemainingStops()),
                    ss.fullTilePath(),
                    ss.totalWalkSteps(),
                    ss.totalWalkSteps()
            );
            installTourPlan(picker, plan);
        }
    }

    private void replanSinglePickerFromCurrentPos(Picker picker, WarehouseGrid grid, GridPos dock, StatsCounter stats) {
        PickerRuntime rt = runtimes.get(picker.getPickerId());
        if (!rt.activePath.isEmpty()) {
            rt.previousPlannedPath = new ArrayList<>(rt.activePath);
        }
        PickTourSolver.TourPlan plan = tourSolver.planRemainingTourToDock(
                grid, picker.getCurrentPos(), dock, picker.getRemainingStops(), pathfinder, stats
        );
        picker.getRemainingStops().clear();
        picker.getRemainingStops().addAll(plan.orderedStops());
        installTourPlan(picker, plan);
    }

    private void installTourPlan(Picker picker, PickTourSolver.TourPlan plan) {
        PickerRuntime rt = runtimes.get(picker.getPickerId());
        rt.activePath = new ArrayList<>(plan.fullTilePath());
        rt.pathCursor = 0;
        activeTours.put(picker.getPickerId(), plan);
    }

    // ---- Telemetry, UI & Validator Getters ----

    public OrderIntakeQueue getIntakeQueue() { return intakeQueue; }
    public WarehousePathfinder getPathfinder() { return pathfinder; }
    public SShapeBaseline getSShapeBaseline() { return sShapeBaseline; }
    public PickerAssigner getPickerAssigner() { return pickerAssigner; }
    public PickTourSolver getTourSolver() { return tourSolver; }
    public TripBuilder getTripBuilder() { return tripBuilder; }
    public LifoCarLoader getLifoLoader() { return lifoLoader; }
    public InboundEngine getInboundEngine() { return inbound; }
    public Map<String, PickTourSolver.TourPlan> getActiveTours() { return Collections.unmodifiableMap(activeTours); }
    public List<PickerMove> getMoveHistory() { return Collections.unmodifiableList(moveHistory); }
    public List<Trip> getBuiltTripsHistory() { return Collections.unmodifiableList(builtTripsHistory); }
    public List<Vehicle> getLoadedVehicles() { return Collections.unmodifiableList(loadedVehicles); }
    public Map<String, Order> getTrackedOrdersById() { return Collections.unmodifiableMap(trackedOrdersById); }
    public Map<String, Integer> getPickTickByCrate() { return Collections.unmodifiableMap(pickTickByCrate); }
    public Map<String, Integer> getDockDropTickByCrate() { return Collections.unmodifiableMap(dockDropTickByCrate); }
    public double getLastReplanLatencyMs() { return lastReplanLatencyMs; }
    public int getLastProposedRehandles() { return lastProposedRehandles; }
    public LifoCarLoader.LoadingComparison getLastLifoComparison() { return lastLifoComparison; }
    public int getMakespanTicks() { return lastActiveTick; }

    public int getTotalPickerWalkSteps() {
        int sum = 0;
        for (Picker p : pickers) sum += p.getTotalWalkSteps();
        return sum;
    }

    public List<GridPos> getCurrentTilePath(String pickerId) {
        PickerRuntime rt = runtimes.get(pickerId);
        return (rt == null) ? List.of() : Collections.unmodifiableList(rt.activePath);
    }

    public List<GridPos> getPreviousTilePath(String pickerId) {
        PickerRuntime rt = runtimes.get(pickerId);
        return (rt == null) ? List.of() : Collections.unmodifiableList(rt.previousPlannedPath);
    }

    public List<GridPos> getWalkedHistory(String pickerId) {
        PickerRuntime rt = runtimes.get(pickerId);
        return (rt == null) ? List.of() : Collections.unmodifiableList(rt.walkedHistory);
    }

    public int getActivePathCursor(String pickerId) {
        PickerRuntime rt = runtimes.get(pickerId);
        return (rt == null) ? 0 : rt.pathCursor;
    }

    public boolean hasActiveWork() {
        if (!unassignedReservedPicks.isEmpty() || !intakeQueue.isEmpty()) return true;
        GridPos dock = inbound.getWarehouseGrid().getDockPos();
        for (Picker p : pickers) {
            PickerRuntime rt = runtimes.get(p.getPickerId());
            if (!p.getRemainingStops().isEmpty() || !rt.carriedAtHand.isEmpty() || !p.getCurrentPos().equals(dock)) {
                return true;
            }
        }
        return false;
    }
}
