package com.factorysim.part3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.TrafficEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * [M3-1.2] FIFO-safe dynamic travel-time evaluator combining traffic jams + periodic tram waits.
 * Enforces non-overtaking monotonicity: for all t1 < t2, arrivalTime(e, t1) <= arrivalTime(e, t2).
 */
public class FifoCostModel {
    private static final int DEFAULT_LOOKBACK_TICKS = 20;

    private final TramSchedule tramSchedule;
    private final List<TrafficEvent> activeJams = new ArrayList<>();

    public FifoCostModel(TramSchedule tramSchedule) {
        this.tramSchedule = tramSchedule;
    }

    public TramSchedule getTramSchedule() {
        return tramSchedule;
    }

    public void addJam(TrafficEvent jam) {
        if (jam != null) {
            activeJams.add(jam);
        }
    }

    public void clearJams() {
        activeJams.clear();
    }

    public int edgeTravelTicks(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        double mult = trafficMultiplier(edge, departTick);
        return Math.max(1, (int) Math.ceil(edge.baseTravelTicks() * mult));
    }

    public int rawArrivalTime(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        int travel = edgeTravelTicks(edge, departTick);
        int arrBeforeTram = departTick + travel;
        int tramWait = tramSchedule.tramWaitTicks(edge.getTo(), arrBeforeTram);
        return arrBeforeTram + tramWait;
    }

    /**
     * FIFO-clamped arrival time guaranteeing non-overtaking even when traffic jams clear.
     */
    public int arrivalTime(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        int safeDepart = Math.max(0, departTick);
        int best = rawArrivalTime(edge, safeDepart);
        int lookbackStart = Math.max(0, safeDepart - DEFAULT_LOOKBACK_TICKS);
        for (int t = lookbackStart; t < safeDepart; t++) {
            best = Math.max(best, rawArrivalTime(edge, t));
        }
        return best;
    }

    public double trafficMultiplier(CityEdge edge, int tick) {
        double mult = 1.0;
        for (TrafficEvent jam : activeJams) {
            if (jam.edgeId() == edge.getId() && tick >= jam.startTick() && tick <= jam.endTick()) {
                mult = Math.max(mult, Math.max(1.0, jam.multiplier()));
            }
        }
        return mult;
    }
}