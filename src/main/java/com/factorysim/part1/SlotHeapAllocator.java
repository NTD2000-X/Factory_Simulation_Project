package com.factorysim.part1;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * [M1-2.3] Min-Heap slot allocator ordered by (distanceToDock ASC, slotId ASC) per zone.
 * Optimal when crates are uniform/unit size (Rearrangement Inequality).
 */
public class SlotHeapAllocator {
    private static final Comparator<ShelfSlot> SLOT_COMPARATOR = Comparator
            .comparingInt(ShelfSlot::getDistanceToDock)
            .thenComparing(ShelfSlot::getSlotId);

    private final Map<Integer, PriorityQueue<ShelfSlot>> zoneHeaps = new HashMap<>();

    public void rebuild(List<ShelfSlot> shelves) {
        zoneHeaps.clear();
        for (ShelfSlot slot : shelves) {
            if (slot.getRemainingCapacity() > 0 && slot.getDistanceToDock() < Integer.MAX_VALUE) {
                zoneHeaps.computeIfAbsent(slot.getZoneId(), z -> new PriorityQueue<>(SLOT_COMPARATOR))
                        .offer(slot);
            }
        }
    }

    public ShelfSlot pollClosestSlot(int zoneId) {
        PriorityQueue<ShelfSlot> pq = zoneHeaps.get(zoneId);
        if (pq == null) return null;
        while (!pq.isEmpty()) {
            ShelfSlot top = pq.peek();
            if (top.getRemainingCapacity() > 0 && top.getDistanceToDock() < Integer.MAX_VALUE) {
                return pq.poll();
            }
            pq.poll();
        }
        return null;
    }

    /**
     * Finds the closest-to-dock slot in crate's zone that fits crate.size(), places the crate,
     * and re-inserts the slot if capacity remains.
     */
    public ShelfSlot placeCrate(Crate crate, StatsCounter stats) {
        PriorityQueue<ShelfSlot> pq = zoneHeaps.get(crate.zoneId());
        if (pq == null || pq.isEmpty()) return null;

        List<ShelfSlot> skipped = new java.util.ArrayList<>();
        ShelfSlot chosen = null;

        while (!pq.isEmpty()) {
            if (stats != null) stats.heapPops++;
            ShelfSlot candidate = pq.poll();
            if (candidate.getDistanceToDock() == Integer.MAX_VALUE || candidate.getRemainingCapacity() <= 0) {
                continue;
            }
            if (candidate.canFit(crate)) {
                chosen = candidate;
                break;
            } else {
                skipped.add(candidate);
            }
        }

        if (chosen != null && chosen.place(crate)) {
            if (chosen.getRemainingCapacity() > 0) {
                pq.offer(chosen);
            }
        }
        for (ShelfSlot s : skipped) {
            pq.offer(s);
        }
        return chosen;
    }
}
