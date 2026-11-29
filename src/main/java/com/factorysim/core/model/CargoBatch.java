package com.factorysim.core.model;

import java.util.List;

public record CargoBatch(
        String batchId,
        String truckId,
        int arrivalTick,
        List<Crate> crates
) {}
