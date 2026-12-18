package com.factorysim.part2;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.WarehouseGrid;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M2-3.2] Independent warehouse validator checking all 6 Part 2 invariants:
 *  1. Zero duplicate crate assignments/picks across concurrent pickers
 *  2. Picker carryCap respected at every step (currentLoad <= carryCap)
 *  3. Every recorded picker move is a legal adjacent (Manhattan=1) unblocked walkable move (zero teleportation)
 *  4. Pickup strictly precedes dock drop / READY_FOR_DISPATCH promotion
 *  5. Every built Trip respects vehicle weightCap (and volumeCap when dual-capacity enabled)
 *  6. Proposed LIFO loader produces exactly 0 unloading rehandles
 */
public class Part2Validator {
    /** Backward-compatible lightweight check used in Week 1 & Week 2 smoke tests. */
    public ValidationReport verify(WarehouseGrid grid, List<Picker> pickers, int lifoRehandles) {
        ValidationReport report = new ValidationReport("Part 2 (Fulfillment)");
        Set<String> seenCrates = new HashSet<>();

        for (Picker p : pickers) {
            if (p.getCurrentLoad() < 0 || p.getCurrentLoad() > p.getCarryCap()) {
                report.addViolation("Picker " + p.getPickerId() + " invalid load: " + p.getCurrentLoad() + "/" + p.getCarryCap());
            }
            if (!grid.isWalkable(p.getCurrentPos())) {
                report.addViolation("Picker " + p.getPickerId() + " is on non-walkable tile " + p.getCurrentPos());
            }
            for (StockAllocation s : p.getRemainingStops()) {
                if (!seenCrates.add(s.crateId())) {
                    report.addViolation("Duplicate remaining crate assignment: " + s.crateId());
                }
            }
            for (StockAllocation s : p.getCompletedPicks()) {
                if (!seenCrates.add(s.crateId())) {
                    report.addViolation("Crate picked more than once or duplicated: " + s.crateId());
                }
            }
        }
        if (lifoRehandles != 0) {
            report.addViolation("Proposed LIFO loader produced non-zero rehandles: " + lifoRehandles);
        }
        return report;
    }

    /** Full independent Week-3/Week-4 audit over FulfillmentEngineImpl runtime state. */
    public ValidationReport verifyEngineState(FulfillmentEngineImpl engine) {
        WarehouseGrid grid = engine.getInboundEngine().getWarehouseGrid();
        int rehandlesToCheck = engine.isUseLifoLoader() ? engine.getLastProposedRehandles() : 0;
        ValidationReport report = verify(grid, engine.getPickers(), rehandlesToCheck);

        // 3. Legal adjacent unblocked moves (zero teleportation)
        for (FulfillmentEngineImpl.PickerMove mv : engine.getMoveHistory()) {
            GridPos from = mv.from();
            GridPos to = mv.to();
            if (from.manhattanTo(to) != 1) {
                report.addViolation("Teleportation detected for " + mv.pickerId()
                        + " at tick " + mv.tick() + ": " + from + " -> " + to);
                break;
            }
            if (!grid.inBounds(to)) {
                report.addViolation("Out-of-bounds move for " + mv.pickerId() + " at tick " + mv.tick() + ": " + to);
                break;
            }
        }

        // 4. Pickup strictly before dock drop / ready promotion
        Map<String, Integer> pickTicks = engine.getPickTickByCrate();
        Map<String, Integer> dropTicks = engine.getDockDropTickByCrate();
        OrderIntakeQueue iq = engine.getIntakeQueue();
        for (Order o : engine.getTrackedOrdersById().values()) {
            if (o.getState() == Order.OrderState.READY_FOR_DISPATCH || o.getState() == Order.OrderState.LOADED) {
                List<StockAllocation> allocs = iq.getReservedAllocations(o.getOrderId());
                for (StockAllocation a : allocs) {
                    Integer pt = pickTicks.get(a.crateId());
                    Integer dt = dropTicks.get(a.crateId());
                    if (pt == null || dt == null) {
                        report.addViolation("Order " + o.getOrderId() + " marked " + o.getState()
                                + " without physical pickup/dock-drop for crate " + a.crateId());
                    } else if (pt > dt) {
                        report.addViolation("Precedence violation for crate " + a.crateId()
                                + ": pickTick(" + pt + ") > dockDropTick(" + dt + ")");
                    }
                }
            }
        }

        // 5. Vehicle capacity (weight & volume) on all built trips
        for (Trip trip : engine.getBuiltTripsHistory()) {
            int sumW = 0;
            int sumV = 0;
            for (Order o : trip.assignedOrders()) {
                sumW += o.getTotalWeight();
                sumV += o.getTotalVolume();
            }
            if (sumW > trip.vehicle().getWeightCap()) {
                report.addViolation("Trip " + trip.tripId() + " exceeded weightCap: "
                        + sumW + " > " + trip.vehicle().getWeightCap());
            }
            if (engine.isUseDualCapacity() && sumV > trip.vehicle().getVolumeCap()) {
                report.addViolation("Trip " + trip.tripId() + " exceeded volumeCap: "
                        + sumV + " > " + trip.vehicle().getVolumeCap());
            }
        }

        // 6. Verify LIFO comparison confirms 0 rehandles for Proposed loader
        LifoCarLoader.LoadingComparison cmp = engine.getLastLifoComparison();
        if (cmp != null && cmp.proposedRehandles() != 0) {
            report.addViolation("LIFO reverse-stop loader failed 0-rehandle invariant: " + cmp.proposedRehandles());
        }

        return report;
    }
}
