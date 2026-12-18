package com.factorysim.part1;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M1-3.1] Independent Part 1 validator checking:
 * 1. Conservation: cratesIn == cratesShelved + cratesRejected
 * 2. Capacity: no negative remainingCapacity and used == sum(crate.size)
 * 3. Zone Match: every crate's zoneId equals its shelf's zoneId
 * 4. Index Parity: InventoryIndex matches physical ShelfSlot contents 1-to-1
 */
public class Part1Validator {

    public ValidationReport verify(WarehouseGrid grid, int totalCratesIn, int rejectedCount) {
        return verify(grid, null, totalCratesIn, rejectedCount);
    }

    public ValidationReport verify(WarehouseGrid grid, InventoryIndex index, int totalCratesIn, int rejectedCount) {
        ValidationReport report = new ValidationReport("Part1-InboundValidator");
        int shelvedCount = 0;
        Set<String> physicalCrateIds = new HashSet<>();

        for (ShelfSlot slot : grid.getShelves()) {
            if (slot.getRemainingCapacity() < 0) {
                report.fail("Slot " + slot.getSlotId() + " has negative remaining capacity: " + slot.getRemainingCapacity());
            }
            if (slot.getRemainingCapacity() > slot.getMaxCapacity()) {
                report.fail("Slot " + slot.getSlotId() + " exceeds max capacity: "
                        + slot.getRemainingCapacity() + " > " + slot.getMaxCapacity());
            }

            int used = 0;
            for (Crate c : slot.getStoredCrates()) {
                used += c.size();
                shelvedCount++;
                if (!physicalCrateIds.add(c.crateId())) {
                    report.fail("Duplicate crate ID found on shelves: " + c.crateId());
                }
                if (c.zoneId() != slot.getZoneId()) {
                    report.fail("Zone mismatch: Crate " + c.crateId() + " (zone " + c.zoneId()
                            + ") placed in slot " + slot.getSlotId() + " (zone " + slot.getZoneId() + ")");
                }
            }

            int expectedRemaining = slot.getMaxCapacity() - used;
            if (slot.getRemainingCapacity() != expectedRemaining) {
                report.fail("Capacity drift in slot " + slot.getSlotId() + ": remaining="
                        + slot.getRemainingCapacity() + ", expected=" + expectedRemaining);
            }
        }

        if (shelvedCount + rejectedCount != totalCratesIn) {
            report.fail("Conservation violated: shelved (" + shelvedCount + ") + rejected ("
                    + rejectedCount + ") != input (" + totalCratesIn + ")");
        }

        if (index != null) {
            Set<String> indexedCrateIds = new HashSet<>();
            for (Map.Entry<String, List<StockAllocation>> entry : index.snapshot().entrySet()) {
                for (StockAllocation alloc : entry.getValue()) {
                    if (!indexedCrateIds.add(alloc.crateId())) {
                        report.fail("Duplicate crate ID in InventoryIndex: " + alloc.crateId());
                    }
                    if (!physicalCrateIds.contains(alloc.crateId())) {
                        report.fail("Ghost crate in InventoryIndex not on any shelf: " + alloc.crateId());
                    }
                }
            }
            if (indexedCrateIds.size() != physicalCrateIds.size()) {
                report.fail("Index parity violated: indexed=" + indexedCrateIds.size()
                        + " vs physical=" + physicalCrateIds.size());
            }
        }

        return report;
    }
}
