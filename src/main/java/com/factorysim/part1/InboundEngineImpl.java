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
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** [M1] Main Part 1 engine wiring sorting, dock BFS, shelf packing, and SKU indexing. */
public class InboundEngineImpl implements InboundEngine {
    public enum PackingMode {
        FIRST_FIT,
        BEST_FIT_TREEMAP,
        CLOSEST_SEGTREE,
        SLOT_HEAP
    }

    public enum SortMode {
        ARRIVAL_ORDER,
        MERGE_SORT,
        COUNTING_RADIX_SORT
    }

    private final WarehouseGrid grid;
    private final DockDistanceMap dockDistanceMap = new DockDistanceMap();
    private final CargoSorter sorter = new CargoSorter();
    private final FirstFitBaseline firstFit = new FirstFitBaseline();
    private final BestFitTreeIndex bestFitTree = new BestFitTreeIndex();
    private final SlotHeapAllocator slotHeap = new SlotHeapAllocator();
    private final Map<Integer, CapacitySegmentTree> zoneSegTrees = new HashMap<>();
    private final InventoryIndex inventoryIndex = new InventoryIndex();
    private final Map<String, ShelfSlot> slotById = new HashMap<>();

    // Atomic reservation tracking: crateId -> orderId, and orderId -> reserved crateIds
    private final Set<String> reservedCrateIds = new HashSet<>();
    private final Map<String, List<String>> reservationsByOrder = new HashMap<>();

    private PackingMode packingMode = PackingMode.BEST_FIT_TREEMAP;
    private SortMode sortMode = SortMode.COUNTING_RADIX_SORT;

    public InboundEngineImpl(WarehouseGrid grid) {
        this.grid = grid;
        for (ShelfSlot s : grid.getShelves()) {
            slotById.put(s.getSlotId(), s);
        }
        rebuildSpatialStructures();
    }

    public void setPackingMode(PackingMode packingMode) {
        this.packingMode = packingMode;
        rebuildSpatialStructures();
    }

    public PackingMode getPackingMode() {
        return packingMode;
    }

    public void setSortMode(SortMode sortMode) {
        this.sortMode = sortMode;
    }

    public SortMode getSortMode() {
        return sortMode;
    }

    public final void rebuildSpatialStructures() {
        dockDistanceMap.recompute(grid);
        bestFitTree.rebuild(grid.getShelves());
        slotHeap.rebuild(grid.getShelves());
        rebuildZoneSegmentTrees();
    }

    private void rebuildZoneSegmentTrees() {
        zoneSegTrees.clear();
        Map<Integer, List<ShelfSlot>> byZone = new HashMap<>();
        for (ShelfSlot s : grid.getShelves()) {
            if (s.getDistanceToDock() < Integer.MAX_VALUE) {
                byZone.computeIfAbsent(s.getZoneId(), z -> new ArrayList<>()).add(s);
            }
        }
        for (Map.Entry<Integer, List<ShelfSlot>> entry : byZone.entrySet()) {
            List<ShelfSlot> sortedByDock = entry.getValue();
            sortedByDock.sort(Comparator.comparingInt(ShelfSlot::getDistanceToDock)
                    .thenComparing(ShelfSlot::getSlotId));
            zoneSegTrees.put(entry.getKey(), new CapacitySegmentTree(sortedByDock));
        }
    }

    @Override
    public PlacementReport receive(CargoBatch batch, int currentTick, StatsCounter stats) {
        List<Crate> orderedCrates = switch (sortMode) {
            case ARRIVAL_ORDER -> new ArrayList<>(batch.crates());
            case MERGE_SORT -> sorter.mergeSort(batch.crates(), stats);
            case COUNTING_RADIX_SORT -> sorter.countingRadixSort(batch.crates(), stats);
        };

        int placed = 0;
        int rejected = 0;
        double weightedDist = 0.0;

        for (Crate crate : orderedCrates) {
            ShelfSlot target = placeSingleCrate(crate, stats);
            if (target != null) {
                inventoryIndex.add(crate, target);
                placed++;
                weightedDist += (double) crate.popularityClass() * target.getDistanceToDock();
            } else {
                rejected++;
            }
        }
        return new PlacementReport(batch.batchId(), placed, rejected, weightedDist);
    }

    private ShelfSlot placeSingleCrate(Crate crate, StatsCounter stats) {
        return switch (packingMode) {
            case FIRST_FIT -> {
                ShelfSlot slot = firstFit.findFirstFit(crate, grid.getShelves(), stats);
                if (slot != null && slot.place(crate)) {
                    yield slot;
                }
                yield null;
            }
            case BEST_FIT_TREEMAP -> bestFitTree.findAndUpdateBestFit(crate, stats);
            case SLOT_HEAP -> slotHeap.placeCrate(crate, stats);
            case CLOSEST_SEGTREE -> {
                CapacitySegmentTree segTree = zoneSegTrees.get(crate.zoneId());
                if (segTree == null) yield null;
                int idx = segTree.queryLeftmostFitting(crate.size(), stats);
                if (idx < 0) yield null;
                ShelfSlot slot = segTree.getSlot(idx);
                if (slot.place(crate)) {
                    segTree.update(idx, slot.getRemainingCapacity());
                    yield slot;
                }
                yield null;
            }
        };
    }

    @Override
    public List<StockAllocation> findStock(String sku, int qty, GridPos nearPosition) {
        List<StockAllocation> all = inventoryIndex.lookup(sku);
        List<StockAllocation> unreserved = new ArrayList<>();
        for (StockAllocation alloc : all) {
            if (!reservedCrateIds.contains(alloc.crateId())) {
                unreserved.add(alloc);
            }
        }
        if (unreserved.size() < qty) {
            return List.of();
        }
        if (nearPosition != null) {
            unreserved.sort(Comparator
                    .comparingInt((StockAllocation a) -> a.accessTile().manhattanTo(nearPosition))
                    .thenComparingInt(StockAllocation::expiryTick)
                    .thenComparing(StockAllocation::crateId));
        }
        return new ArrayList<>(unreserved.subList(0, qty));
    }

    @Override
    public synchronized boolean reserveStock(String orderId, List<StockAllocation> allocations) {
        if (allocations == null || allocations.isEmpty()) {
            return false;
        }
        if (reservationsByOrder.containsKey(orderId)) {
            return false;
        }
        Set<String> batchIds = new HashSet<>();
        for (StockAllocation alloc : allocations) {
            if (reservedCrateIds.contains(alloc.crateId()) || !batchIds.add(alloc.crateId())) {
                return false;
            }
        }
        List<String> locked = new ArrayList<>(allocations.size());
        for (StockAllocation alloc : allocations) {
            reservedCrateIds.add(alloc.crateId());
            locked.add(alloc.crateId());
        }
        reservationsByOrder.put(orderId, locked);
        return true;
    }

    @Override
    public synchronized void releaseReservation(String orderId) {
        List<String> locked = reservationsByOrder.remove(orderId);
        if (locked != null) {
            reservedCrateIds.removeAll(locked);
        }
    }

    @Override
    public int distanceToDock(String slotId) {
        ShelfSlot s = slotById.get(slotId);
        return s == null ? Integer.MAX_VALUE : s.getDistanceToDock();
    }

    @Override
    public void onAisleBlocked(GridPos cell) {
        grid.blockAisle(cell);
        rebuildSpatialStructures();
    }

    public void unblockAisle(GridPos cell) {
        grid.unblockAisle(cell);
        rebuildSpatialStructures();
    }

    @Override
    public WarehouseGrid getWarehouseGrid() {
        return grid;
    }

    public InventoryIndex getInventoryIndex() {
        return inventoryIndex;
    }
}
