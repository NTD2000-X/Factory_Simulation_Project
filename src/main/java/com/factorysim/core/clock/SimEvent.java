package com.factorysim.core.clock;

import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.TrafficEvent;

/**
 * Immutable event record ordered deterministically by (tick ASC, sequenceId ASC).
 */
public record SimEvent(
        int tick,
        long sequenceId,
        EventType type,
        CargoBatch cargoBatch,
        Order order,
        GridPos gridPos,
        TrafficEvent trafficEvent
) implements Comparable<SimEvent> {

    @Override
    public int compareTo(SimEvent other) {
        int cmp = Integer.compare(this.tick, other.tick);
        return (cmp != 0) ? cmp : Long.compare(this.sequenceId, other.sequenceId);
    }

    public static SimEvent truckArrival(int tick, long seq, CargoBatch batch) {
        return new SimEvent(tick, seq, EventType.TRUCK_ARRIVAL, batch, null, null, null);
    }

    public static SimEvent orderArrival(int tick, long seq, Order order, boolean rush) {
        return new SimEvent(tick, seq, rush ? EventType.RUSH_ORDER : EventType.ORDER_ARRIVAL, null, order, null, null);
    }

    public static SimEvent aisleBlocked(int tick, long seq, GridPos pos) {
        return new SimEvent(tick, seq, EventType.AISLE_BLOCKED, null, null, pos, null);
    }

    public static SimEvent traffic(int tick, long seq, EventType type, TrafficEvent ev) {
        return new SimEvent(tick, seq, type, null, null, null, ev);
    }
}
