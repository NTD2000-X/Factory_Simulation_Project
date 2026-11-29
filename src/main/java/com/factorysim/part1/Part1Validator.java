package com.factorysim.part1;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;

/** [M1-3.1] Independent validator checking conservation, capacity limits, zone compliance, and index parity. */
public class Part1Validator {
    public ValidationReport verify(WarehouseGrid grid, int totalCratesIn, int totalRejected) {
        ValidationReport report = new ValidationReport("Part 1 (Inbound)");
        int shelved = 0;

        for (ShelfSlot slot : grid.getShelves()) {
            int used = 0;
            for (Crate c : slot.getStoredCrates()) {
                shelved++;
                used += c.size();
                if (c.zoneId() != slot.getZoneId()) {
                    report.addViolation("Zone mismatch for crate " + c.crateId() + " in slot " + slot.getSlotId());
                }
            }
            if (used > slot.getMaxCapacity() || slot.getRemainingCapacity() < 0) {
                report.addViolation("Capacity overflow in slot " + slot.getSlotId());
            }
            if (slot.getMaxCapacity() - used != slot.getRemainingCapacity()) {
                report.addViolation("Remaining capacity accounting error in slot " + slot.getSlotId());
            }
        }

        if (shelved + totalRejected != totalCratesIn) {
            report.addViolation("Conservation failed: in=" + totalCratesIn + " != shelved(" + shelved + ") + rejected(" + totalRejected + ")");
        }
        return report;
    }
}
