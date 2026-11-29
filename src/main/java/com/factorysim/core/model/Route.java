package com.factorysim.core.model;

import java.util.List;

public record Route(
        String tripId,
        List<Integer> orderedStopNodes,
        List<Order> orderedOrders,
        List<RouteLeg> legs,
        int totalTravelTicks,
        int totalTramWaitTicks,
        int graphVersionUsed
) {}
