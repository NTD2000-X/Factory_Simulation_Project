package com.factorysim.core.model;

public record TrafficEvent(
        String eventId,
        TrafficEventType type,
        int edgeId,
        String tramLineId,
        double multiplier,
        int startTick,
        int endTick
) {
    public enum TrafficEventType { JAM, CLOSURE, REOPEN, TRAM_SHIFT }
}
