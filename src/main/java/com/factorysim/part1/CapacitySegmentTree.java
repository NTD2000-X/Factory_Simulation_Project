package com.factorysim.part1;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.ShelfSlot;

import java.util.List;

/**
 * [M1-2.3] Max-Remaining-Capacity Segment Tree over shelves ordered by distanceToDock ASC.
 * Finds the CLOSEST-TO-DOCK feasible shelf (remainingCap >= size) in guaranteed O(log S) time.
 */
public class CapacitySegmentTree {
    private final int n;
    private final int[] maxCap;
    private final List<ShelfSlot> orderedSlots;

    public CapacitySegmentTree(List<ShelfSlot> slotsSortedByDockDist) {
        this.orderedSlots = slotsSortedByDockDist;
        this.n = Math.max(1, slotsSortedByDockDist.size());
        this.maxCap = new int[4 * n];
        if (!slotsSortedByDockDist.isEmpty()) {
            build(1, 0, n - 1);
        }
    }

    private void build(int node, int l, int r) {
        if (l == r) {
            maxCap[node] = orderedSlots.get(l).getRemainingCapacity();
            return;
        }
        int mid = (l + r) >>> 1;
        build(node << 1, l, mid);
        build((node << 1) | 1, mid + 1, r);
        maxCap[node] = Math.max(maxCap[node << 1], maxCap[(node << 1) | 1]);
    }

    /** Returns leftmost leaf index with remainingCapacity >= requiredSize, or -1 if none fits. */
    public int queryLeftmostFitting(int requiredSize, StatsCounter stats) {
        if (orderedSlots.isEmpty() || maxCap[1] < requiredSize) return -1;
        return query(1, 0, n - 1, requiredSize, stats);
    }

    private int query(int node, int l, int r, int req, StatsCounter stats) {
        stats.treeQueries++;
        if (l == r) return l;
        int mid = (l + r) >>> 1;
        if (maxCap[node << 1] >= req) {
            return query(node << 1, l, mid, req, stats);
        }
        return query((node << 1) | 1, mid + 1, r, req, stats);
    }

    public void update(int index, int newRemainingCap) {
        update(1, 0, n - 1, index, newRemainingCap);
    }

    private void update(int node, int l, int r, int idx, int val) {
        if (l == r) {
            maxCap[node] = val;
            return;
        }
        int mid = (l + r) >>> 1;
        if (idx <= mid) update(node << 1, l, mid, idx, val);
        else update((node << 1) | 1, mid + 1, r, idx, val);
        maxCap[node] = Math.max(maxCap[node << 1], maxCap[(node << 1) | 1]);
    }

    public ShelfSlot getSlot(int index) {
        return orderedSlots.get(index);
    }
}
