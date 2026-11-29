package com.factorysim.part1;

import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** [M1-2.2 / M1-4.1] O(1) average SKU inverted index (upgradeable to FEFO Min-Heap in Week 4). */
public class InventoryIndex {
    private final Map<String, List<StockAllocation>> skuMap = new HashMap<>();

    public void add(Crate crate, ShelfSlot slot) {
        skuMap.computeIfAbsent(crate.sku(), k -> new ArrayList<>())
                .add(new StockAllocation(slot.getSlotId(), slot.getAccessTile(), crate.sku(), crate.crateId(), 1, crate.expiryTick()));
    }

    public List<StockAllocation> lookup(String sku) {
        return skuMap.getOrDefault(sku, Collections.emptyList());
    }

    public Map<String, List<StockAllocation>> rawMap() {
        return Collections.unmodifiableMap(skuMap);
    }
}
