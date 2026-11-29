package com.factorysim.core.model;

public record StockAllocation(
        String slotId,
        GridPos accessTile,
        String sku,
        String crateId,
        int qty,
        int expiryTick
) {}
