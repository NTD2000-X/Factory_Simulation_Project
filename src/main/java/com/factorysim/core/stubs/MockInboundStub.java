package com.factorysim.core.stubs;

import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;

import java.util.List;

/** Lightweight stub allowing Member 2 to build & demo Part 2 standalone. */
public class MockInboundStub implements InboundEngine {
    private final WarehouseGrid grid;

    public MockInboundStub(WarehouseGrid grid) {
        this.grid = grid;
    }

    @Override
    public PlacementReport receive(CargoBatch batch, int currentTick, StatsCounter stats) {
        return new PlacementReport(batch.batchId(), batch.crates().size(), 0, 0.0);
    }

    @Override
    public List<StockAllocation> findStock(String sku, int qty, GridPos nearPosition) {
        return List.of(new StockAllocation("S-001", new GridPos(3, 2), sku, "MOCK-CRATE", qty, 500));
    }

    @Override
    public boolean reserveStock(String orderId, List<StockAllocation> allocations) { return true; }

    @Override
    public void releaseReservation(String orderId) {}

    @Override
    public int distanceToDock(String slotId) { return 10; }

    @Override
    public void onAisleBlocked(GridPos cell) { grid.blockAisle(cell); }

    @Override
    public WarehouseGrid getWarehouseGrid() { return grid; }
}
