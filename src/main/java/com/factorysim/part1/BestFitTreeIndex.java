package com.factorysim.part1;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeMap;

/**
 * [M1-2.3] O(log S) Best-Fit shelf lookup backed by per-zone TreeMap<Integer, PriorityQueue<ShelfSlot>>.
 * Outer TreeMap keys by remainingCapacity (ceilingEntry finds tightest fit);
 * Inner Min-Heap breaks ties by (distanceToDock ASC, slotId ASC).
 */
public class BestFitTreeIndex {
    private static final Comparator<ShelfSlot> DOCK_TIE_BREAK = Comparator
            .comparingInt(ShelfSlot::getDistanceToDock)
            .thenComparing(ShelfSlot::getSlotId);

    private final Map<Integer, TreeMap<Integer, PriorityQueue<ShelfSlot>>> zoneTrees = new HashMap<>();

    public void rebuild(List<ShelfSlot> shelves) {
        zoneTrees.clear();
        for (ShelfSlot slot : shelves) {
            insertSlot(slot);
        }
    }

    private void insertSlot(ShelfSlot slot) {
        int rem = slot.getRemainingCapacity();
        if (rem <= 0 || slot.getDistanceToDock() == Integer.MAX_VALUE) {
            return;
        }
        zoneTrees.computeIfAbsent(slot.getZoneId(), z -> new TreeMap<>())
                .computeIfAbsent(rem, cap -> new PriorityQueue<>(DOCK_TIE_BREAK))
                .offer(slot);
    }

    /**
     * Finds the tightest-fitting feasible shelf in crate's zone (tie-broken by shortest dock distance),
     * places the crate onto it, and re-indexes the shelf under its updated remainingCapacity in O(log S).
     */
    public ShelfSlot findAndUpdateBestFit(Crate crate, StatsCounter stats) {
        if (stats != null) stats.treeQueries++;
        TreeMap<Integer, PriorityQueue<ShelfSlot>> tree = zoneTrees.get(crate.zoneId());
        if (tree == null || tree.isEmpty()) {
            return null;
        }

        Map.Entry<Integer, PriorityQueue<ShelfSlot>> entry = tree.ceilingEntry(crate.size());
        while (entry != null) {
            PriorityQueue<ShelfSlot> bucket = entry.getValue();
            while (!bucket.isEmpty()) {
                ShelfSlot candidate = bucket.peek();
                // Clean up stale entries if remainingCapacity changed externally or dock became unreachable
                if (candidate.getRemainingCapacity() != entry.getKey()
                        || candidate.getDistanceToDock() == Integer.MAX_VALUE) {
                    bucket.poll();
                    continue;
                }
                if (candidate.canFit(crate)) {
                    bucket.poll();
                    if (bucket.isEmpty()) {
                        tree.remove(entry.getKey());
                    }
                    if (candidate.place(crate)) {
                        insertSlot(candidate);
                        return candidate;
                    }
                    return null;
                }
                break;
            }
            if (bucket.isEmpty()) {
                tree.remove(entry.getKey());
            }
            entry = tree.higherEntry(entry.getKey());
            if (stats != null && entry != null) stats.treeQueries++;
        }
        return null;
    }
}
