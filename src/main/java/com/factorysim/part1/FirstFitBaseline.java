package com.factorysim.part1;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;

import java.util.List;

/** [M1-2.2] Naive O(N * S) arrival-order First-Fit linear scan baseline. */
public class FirstFitBaseline {
    public ShelfSlot findFirstFit(Crate crate, List<ShelfSlot> shelves, StatsCounter stats) {
        for (ShelfSlot slot : shelves) {
            stats.shelvesScanned++;
            if (slot.canFit(crate)) {
                return slot;
            }
        }
        return null;
    }
}
