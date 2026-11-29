package com.factorysim.core.model;

import java.util.List;

public record RouteLeg(
        int fromStop,
        int toStop,
        List<Integer> nodePath,
        int departTick,
        int arriveTick,
        int tramWaitTicks
) {}
