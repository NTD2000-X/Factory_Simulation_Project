package com.factorysim.core.stubs;

import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M2-1.2] Configurable in-memory InboundEngine stub supporting realistic stock lookup
 * and strictly atomic reservation (0 partial locks on conflict) for Member 2 standalone
 * tests and Tab 2 standalone demo mode.
 */
public class MockInboundStub implements InboundEngine {
    private final WarehouseGrid grid;
    private final Map<String, StockAllocation> stockByCrateId = new LinkedHashMap<>();
    private final Map<String, String> reservedCrateToOrder = new HashMap<>();
    private final Map<String, List<String>> orderToReservedCrates = new HashMap<>();

    public MockInboundStub(WarehouseGrid grid) {
        this.grid = grid;
        populateDemoStock();
    }

    /** Seeds deterministic demo stock matching catalog_and_cargo.csv SKUs onto grid shelves. */
    public final void populateDemoStock() {
        clearStock();
        String[] skus = {
                "SKU-A01", "SKU-A02", "SKU-A03",
                "SKU-B01", "SKU-B02", "SKU-B03",
                "SKU-C01", "SKU-C02", "SKU-C03",
                "SKU-D01", "SKU-D02", "SKU-D03"
        };
        List<ShelfSlot> shelves = grid.getShelves();
        int crateSeq = 1;
        for (int i = 0; i < skus.length; i++) {
            String sku = skus[i];
            for (int copy = 0; copy < 2; copy++) {
                String slotId = shelves.isEmpty() ? "S-001" : shelves.get((i * 2 + copy) % shelves.size()).getSlotId();
                GridPos access = shelves.isEmpty() ? new GridPos(3, 2) : shelves.get((i * 2 + copy) % shelves.size()).getAccessTile();
                String crateId = String.format("MOCK-C%04d", crateSeq++);
                addStock(sku, slotId, access, crateId, 300 + crateSeq * 10);
            }
        }
    }

    public void clearStock() {
        stockByCrateId.clear();
        reservedCrateToOrder.clear();
        orderToReservedCrates.clear();
    }

    public void addStock(String sku, String slotId, GridPos accessTile, String crateId, int expiryTick) {
        stockByCrateId.put(crateId, new StockAllocation(slotId, accessTile, sku, crateId, 1, expiryTick));
    }

    @Override
    public PlacementReport receive(CargoBatch batch, int currentTick, StatsCounter stats) {
        List<ShelfSlot> shelves = grid.getShelves();
        int placed = 0;
        for (Crate c : batch.crates()) {
            String slotId = shelves.isEmpty() ? "S-001" : shelves.get(placed % shelves.size()).getSlotId();
            GridPos access = shelves.isEmpty() ? new GridPos(3, 2) : shelves.get(placed % shelves.size()).getAccessTile();
            addStock(c.sku(), slotId, access, c.crateId(), c.expiryTick());
            placed++;
        }
        return new PlacementReport(batch.batchId(), placed, 0, 0.0);
    }

    @Override
    public List<StockAllocation> findStock(String sku, int qty, GridPos nearPosition) {
        if (sku == null || qty <= 0) {
            return Collections.emptyList();
        }
        GridPos ref = (nearPosition != null) ? nearPosition : grid.getDockPos();
        List<StockAllocation> available = new ArrayList<>();
        for (StockAllocation alloc : stockByCrateId.values()) {
            if (alloc.sku().equals(sku) && !reservedCrateToOrder.containsKey(alloc.crateId())) {
                available.add(alloc);
            }
        }
        if (available.size() < qty) {
            return Collections.emptyList();
        }
        available.sort(Comparator
                .comparingInt((StockAllocation a) -> a.accessTile().manhattanTo(ref))
                .thenComparingInt(StockAllocation::expiryTick)
                .thenComparing(StockAllocation::crateId));
        return new ArrayList<>(available.subList(0, qty));
    }

    @Override
    public boolean reserveStock(String orderId, List<StockAllocation> allocations) {
        if (orderId == null || orderId.isBlank() || allocations == null || allocations.isEmpty()) {
            return false;
        }
        // Phase 1: Validate every requested crate is present, unreserved, and unique (0 partial locks)
        Set<String> seenCrates = new HashSet<>();
        for (StockAllocation alloc : allocations) {
            String cid = alloc.crateId();
            if (!stockByCrateId.containsKey(cid) || reservedCrateToOrder.containsKey(cid) || !seenCrates.add(cid)) {
                return false;
            }
        }
        // Phase 2: Commit atomically
        List<String> locked = new ArrayList<>(allocations.size());
        for (StockAllocation alloc : allocations) {
            reservedCrateToOrder.put(alloc.crateId(), orderId);
            locked.add(alloc.crateId());
        }
        orderToReservedCrates.computeIfAbsent(orderId, k -> new ArrayList<>()).addAll(locked);
        return true;
    }

    @Override
    public void releaseReservation(String orderId) {
        List<String> locked = orderToReservedCrates.remove(orderId);
        if (locked == null) return;
        for (String cid : locked) {
            if (orderId.equals(reservedCrateToOrder.get(cid))) {
                reservedCrateToOrder.remove(cid);
            }
        }
    }

    @Override
    public int distanceToDock(String slotId) {
        for (ShelfSlot s : grid.getShelves()) {
            if (s.getSlotId().equals(slotId)) {
                return s.getAccessTile().manhattanTo(grid.getDockPos());
            }
        }
        return Integer.MAX_VALUE;
    }

    @Override
    public void onAisleBlocked(GridPos cell) {
        grid.blockAisle(cell);
    }

    @Override
    public WarehouseGrid getWarehouseGrid() {
        return grid;
    }

    // ---- Inspection helpers for Week-1 atomic reservation JUnit tests ----

    public boolean isCrateReserved(String crateId) {
        return reservedCrateToOrder.containsKey(crateId);
    }

    public int getReservedCrateCount() {
        return reservedCrateToOrder.size();
    }

    public Set<String> getReservedOrderIds() {
        return Collections.unmodifiableSet(orderToReservedCrates.keySet());
    }

    public int getAvailableCount(String sku) {
        int count = 0;
        for (StockAllocation alloc : stockByCrateId.values()) {
            if (alloc.sku().equals(sku) && !reservedCrateToOrder.containsKey(alloc.crateId())) {
                count++;
            }
        }
        return count;
    }
}
