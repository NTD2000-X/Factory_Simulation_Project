package com.factorysim.core.model;

public record Crate(
        String crateId,
        String sku,
        int size,
        int weight,
        int zoneId,
        int popularityClass,
        int expiryTick,
        int arrivalTick
) {}
