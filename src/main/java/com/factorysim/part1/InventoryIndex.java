package com.factorysim.part1;

import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * [M1-2.2 & M1-4.1] Inverted SKU lookup index: HashMap<String, PriorityQueue<StockAllocation>>
 * keyed by (expiryTick ASC, crateId ASC) so perishable items follow First-Expired-First-Out (FEFO)
 * in O(1) average lookup and O(log M) insertion/removal.
 */
public class InventoryIndex {
    private static final Comparator<StockAllocation> FEFO_COMPARATOR = Comparator
            .comparingInt(StockAllocation::expiryTick)
            .thenComparing(StockAllocation::crateId);

    private final Map<String, PriorityQueue<StockAllocation>> skuHeaps = new HashMap<>();
    private final Map<String, List<StockAllocation>> skuLists = new HashMap<>();

    public void add(Crate crate, ShelfSlot slot) {
        StockAllocation alloc = new StockAllocation(
                slot.getSlotId(),
                slot.getAccessTile(),
                crate.sku(),
                crate.crateId(),
                1,
                crate.expiryTick()
        );
        skuHeaps.computeIfAbsent(crate.sku(), k -> new PriorityQueue<>(FEFO_COMPARATOR)).offer(alloc);
        skuLists.computeIfAbsent(crate.sku(), k -> new ArrayList<>()).add(alloc);
    }

    /** Returns all allocations for a SKU ordered by earliest expiry first (FEFO). */
    public List<StockAllocation> lookup(String sku) {
        PriorityQueue<StockAllocation> heap = skuHeaps.get(sku);
        if (heap == null || heap.isEmpty()) {
            return List.of();
        }
        List<StockAllocation> sorted = new ArrayList<>(heap);
        sorted.sort(FEFO_COMPARATOR);
        return sorted;
    }

    /** Peeks the single earliest-expiring allocation for a SKU in O(1) time. */
    public StockAllocation peekEarliestExpiry(String sku) {
        PriorityQueue<StockAllocation> heap = skuHeaps.get(sku);
        return (heap == null || heap.isEmpty()) ? null : heap.peek();
    }

    public int totalIndexedCrates() {
        int total = 0;
        for (List<StockAllocation> list : skuLists.values()) {
            total += list.size();
        }
        return total;
    }

    public void clear() {
        skuHeaps.clear();
        skuLists.clear();
    }

    public Map<String, List<StockAllocation>> snapshot() {
        Map<String, List<StockAllocation>> copy = new HashMap<>();
        for (Map.Entry<String, List<StockAllocation>> e : skuLists.entrySet()) {
            copy.put(e.getKey(), List.copyOf(e.getValue()));
        }
        return copy;
    }

    /** Backward-compatible alias for snapshot(). */
    public Map<String, List<StockAllocation>> rawMap() {
        return snapshot();
    }
}
