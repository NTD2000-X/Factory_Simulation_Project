package com.factorysim.core.contracts;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.List;

/** Frozen Week-1 Contract — Part 1 (Member 1). */
public interface InboundEngine {
    record PlacementReport(String batchId, int placedCount, int rejectedCount, double weightedPickDistance) {}

    PlacementReport receive(CargoBatch batch, int currentTick, StatsCounter stats);
    List<StockAllocation> findStock(String sku, int qty, GridPos nearPosition);
    boolean reserveStock(String orderId, List<StockAllocation> allocations);
    void releaseReservation(String orderId);
    int distanceToDock(String slotId);
    void onAisleBlocked(GridPos cell);
    WarehouseGrid getWarehouseGrid();
}
