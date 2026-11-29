package com.factorysim.core.model;

public record CityNode(
        int id,
        double x,
        double y,
        boolean isDepot,
        boolean isTramCrossing
) {}
