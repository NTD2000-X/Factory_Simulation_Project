package com.factorysim.core.model;

import java.util.List;

public record Trip(
        String tripId,
        Vehicle vehicle,
        List<Order> assignedOrders,
        int dispatchTick,
        double totalValue,
        int totalWeight
) {}
