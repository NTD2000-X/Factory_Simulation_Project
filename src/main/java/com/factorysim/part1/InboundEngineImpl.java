package com.factorysim.part1;

import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** [M1] Main Part 1 engine wiring sorting, dock BFS, shelf packing, and SKU indexing. */
public class InboundEngineImpl implements InboundEngine {
    private final WarehouseGrid grid;
    private final DockDistanceMap dockDistanceMap = new DockDistanceMap();
    private final CargoSorter sorter = new CargoSorter();
    private final FirstFitBaseline firstFit = new FirstFitBaseline();
    private final InventoryIndex inventoryIndex = new InventoryIndex();
    private final Map<String, ShelfSlot> slotById = new HashMap<>();

    public InboundEngineImpl(WarehouseGrid grid) {
        this.grid = grid;
        for (ShelfSlot s : grid.getShelves()) {
            slotById.put(s.getSlotId(), s);
        }
        dockDistanceMap.recompute(grid);
    }

    @Override
    public PlacementReport receive(CargoBatch batch, int currentTick, StatsCounter stats) {
        List<Crate> sorted = sorter.mergeSort(batch.crates(), stats);
        int placed = 0;
        int rejected = 0;
        double weightedDist = 0.0;

        // TODO [M1-2.3]: Route through BestFitTreeIndex / CapacitySegmentTree when Proposed mode is active
        for (Crate crate : sorted) {
            ShelfSlot target = firstFit.findFirstFit(crate, grid.getShelves(), stats);
            if (target != null && target.place(crate)) {
                inventoryIndex.add(crate, target);
                placed++;
                weightedDist += (double) crate.popularityClass() * target.getDistanceToDock();
            } else {
                rejected++;
            }
        }
        return new PlacementReport(batch.batchId(), placed, rejected, weightedDist);
    }

    @Override
    public List<StockAllocation> findStock(String sku, int qty, GridPos nearPosition) {
        List<StockAllocation> available = inventoryIndex.lookup(sku);
        if (available.size() < qty) return List.of();
        return new ArrayList<>(available.subList(0, qty));
    }

    @Override
    public boolean reserveStock(String orderId, List<StockAllocation> allocations) {
        // TODO [M1-2.3]: Enforce atomic reservation tracking so two pickers never double-reserve a crate
        return !allocations.isEmpty();
    }

    @Override
    public void releaseReservation(String orderId) {
        // TODO [M1-2.3]: Release reservation on backorder/cancellation
    }

    @Override
    public int distanceToDock(String slotId) {
        ShelfSlot s = slotById.get(slotId);
        return s == null ? Integer.MAX_VALUE : s.getDistanceToDock();
    }

    @Override
    public void onAisleBlocked(GridPos cell) {
        grid.blockAisle(cell);
        dockDistanceMap.recompute(grid);
    }

    @Override
    public WarehouseGrid getWarehouseGrid() {
        return grid;
    }

    public InventoryIndex getInventoryIndex() {
        return inventoryIndex;
    }
}
