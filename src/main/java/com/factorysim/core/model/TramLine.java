package com.factorysim.core.model;

import java.util.List;

public record TramLine(
        String lineId,
        List<Integer> crossingNodes,
        int periodTicks,
        int phaseOffsetTicks,
        int blockDurationTicks
) {}
