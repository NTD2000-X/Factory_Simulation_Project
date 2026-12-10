package com.factorysim.part2;

import com.factorysim.core.model.Picker;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * [M2-2.2] Multi-picker work assignment:
 *  - Proposed: Spatial Zone/Aisle Batching + Least-Loaded Greedy assignment
 *  - Baseline: Round-Robin FIFO assignment (arrival order across pickers)
 *
 * Guarantees: every StockAllocation is assigned to at most one picker, and no
 * picker ever exceeds carryCap. Excess picks are returned explicitly as unassigned.
 */
public class PickerAssigner {
    public record AssignmentResult(
            Map<String, List<StockAllocation>> assignedByPicker,
            List<StockAllocation> unassigned
    ) {}

    /** Default entry point delegating to Proposed Zone/Aisle Batching + Least-Loaded Greedy. */
    public void assignBatch(List<Picker> pickers, List<StockAllocation> picks) {
        assignZoneBatchedLeastLoaded(pickers, picks, null);
    }

    /**
     * Proposed strategy: clusters pending picks spatially by warehouse wing/aisle
     * (keeping nearby shelves together) and assigns balanced batches to the
     * least-loaded picker with sufficient remaining carry capacity.
     */
    public AssignmentResult assignZoneBatchedLeastLoaded(List<Picker> pickers,
                                                         List<StockAllocation> picks,
                                                         WarehouseGrid grid) {
        Map<String, List<StockAllocation>> assignedMap = initResultMap(pickers);
        if (pickers == null || pickers.isEmpty() || picks == null || picks.isEmpty()) {
            return new AssignmentResult(assignedMap, picks == null ? List.of() : List.copyOf(picks));
        }

        List<StockAllocation> uniquePicks = deduplicatePicks(picks);
        int midCol = (grid != null) ? (grid.getCols() / 2) : 12;

        // Sort spatially: West wing (0) vs East wing (1), then aisle row ASC, then col ASC
        uniquePicks.sort(Comparator
                .comparingInt((StockAllocation a) -> a.accessTile().col() < midCol ? 0 : 1)
                .thenComparingInt(a -> a.accessTile().row())
                .thenComparingInt(a -> a.accessTile().col())
                .thenComparing(StockAllocation::crateId));

        int totalSpareCap = 0;
        int maxPickerCap = 1;
        for (Picker p : pickers) {
            int spare = spareCapacity(p);
            totalSpareCap += spare;
            maxPickerCap = Math.max(maxPickerCap, spare);
        }

        int assignableCount = Math.min(uniquePicks.size(), totalSpareCap);
        int targetBatchSize = Math.max(1, (int) Math.ceil((double) assignableCount / pickers.size()));
        targetBatchSize = Math.min(targetBatchSize, maxPickerCap);

        List<List<StockAllocation>> batches = new ArrayList<>();
        for (int i = 0; i < uniquePicks.size(); i += targetBatchSize) {
            batches.add(new ArrayList<>(uniquePicks.subList(i, Math.min(i + targetBatchSize, uniquePicks.size()))));
        }

        List<StockAllocation> unassigned = new ArrayList<>();
        for (List<StockAllocation> batch : batches) {
            Picker target = findLeastLoadedFitting(pickers, batch.size());
            if (target != null) {
                commitToPicker(target, batch, assignedMap);
            } else {
                for (StockAllocation pick : batch) {
                    Picker singleTarget = findLeastLoadedFitting(pickers, 1);
                    if (singleTarget != null) {
                        commitToPicker(singleTarget, List.of(pick), assignedMap);
                    } else {
                        unassigned.add(pick);
                    }
                }
            }
        }

        return new AssignmentResult(assignedMap, Collections.unmodifiableList(unassigned));
    }

    /**
     * Baseline strategy: Round-Robin FIFO assignment in raw arrival order without
     * spatial clustering, mixing distant aisles across pickers.
     */
    public AssignmentResult assignRoundRobinFifo(List<Picker> pickers, List<StockAllocation> picks) {
        Map<String, List<StockAllocation>> assignedMap = initResultMap(pickers);
        if (pickers == null || pickers.isEmpty() || picks == null || picks.isEmpty()) {
            return new AssignmentResult(assignedMap, picks == null ? List.of() : List.copyOf(picks));
        }

        List<StockAllocation> uniquePicks = deduplicatePicks(picks);
        List<StockAllocation> unassigned = new ArrayList<>();
        int rrCursor = 0;
        int nPickers = pickers.size();

        for (StockAllocation pick : uniquePicks) {
            Picker chosen = null;
            for (int attempt = 0; attempt < nPickers; attempt++) {
                Picker candidate = pickers.get((rrCursor + attempt) % nPickers);
                if (spareCapacity(candidate) >= 1) {
                    chosen = candidate;
                    rrCursor = (rrCursor + attempt + 1) % nPickers;
                    break;
                }
            }
            if (chosen != null) {
                commitToPicker(chosen, List.of(pick), assignedMap);
            } else {
                unassigned.add(pick);
            }
        }
        return new AssignmentResult(assignedMap, Collections.unmodifiableList(unassigned));
    }

    private Map<String, List<StockAllocation>> initResultMap(List<Picker> pickers) {
        Map<String, List<StockAllocation>> map = new LinkedHashMap<>();
        if (pickers != null) {
            for (Picker p : pickers) {
                map.put(p.getPickerId(), new ArrayList<>());
            }
        }
        return map;
    }

    private List<StockAllocation> deduplicatePicks(List<StockAllocation> picks) {
        List<StockAllocation> unique = new ArrayList<>(picks.size());
        Set<String> seenCrateIds = new HashSet<>();
        for (StockAllocation alloc : picks) {
            if (seenCrateIds.add(alloc.crateId())) {
                unique.add(alloc);
            }
        }
        return unique;
    }

    private int activeJobCount(Picker p) {
        return p.getCurrentLoad() + p.getRemainingStops().size();
    }

    private int spareCapacity(Picker p) {
        return Math.max(0, p.getCarryCap() - activeJobCount(p));
    }

    private Picker findLeastLoadedFitting(List<Picker> pickers, int requiredSlots) {
        Picker best = null;
        int bestLoad = Integer.MAX_VALUE;
        for (Picker p : pickers) {
            if (spareCapacity(p) >= requiredSlots) {
                int load = activeJobCount(p);
                if (load < bestLoad) {
                    bestLoad = load;
                    best = p;
                }
            }
        }
        return best;
    }

    private void commitToPicker(Picker picker, List<StockAllocation> batch,
                                Map<String, List<StockAllocation>> assignedMap) {
        picker.getRemainingStops().addAll(batch);
        assignedMap.get(picker.getPickerId()).addAll(batch);
    }
}
