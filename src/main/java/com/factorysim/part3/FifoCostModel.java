package com.factorysim.part3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.TrafficEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M3-1.2] O(1)-indexed FIFO-safe dynamic travel-time evaluator combining traffic jams + periodic tram waits.
 * Enforces non-overtaking monotonicity: for all t1 < t2, arrivalTime(e, t1) <= arrivalTime(e, t2).
 */
public class FifoCostModel {
    private final TramSchedule tramSchedule;
    private final Map<Integer, List<TrafficEvent>> jamsByEdge = new HashMap<>();

    public FifoCostModel(TramSchedule tramSchedule) {
        this.tramSchedule = tramSchedule;
    }

    public TramSchedule getTramSchedule() {
        return tramSchedule;
    }

    public void addJam(TrafficEvent jam) {
        if (jam != null) {
            jamsByEdge.computeIfAbsent(jam.edgeId(), k -> new ArrayList<>()).add(jam);
        }
    }

    public void clearJams() {
        jamsByEdge.clear();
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
     * Exact O(jams_on_edge) FIFO-clamped arrival time guaranteeing non-overtaking for all ticks.
     */
    public int arrivalTime(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        int safeDepart = Math.max(0, departTick);
        int best = rawArrivalTime(edge, safeDepart);
        List<TrafficEvent> edgeJams = jamsByEdge.get(edge.getId());
        if (edgeJams != null) {
            for (TrafficEvent jam : edgeJams) {
                int end = jam.endTick();
                if (end >= 0 && end < safeDepart && jam.startTick() <= end) {
                    best = Math.max(best, rawArrivalTime(edge, end));
                }
            }
        }
        return best;
    }

    public double trafficMultiplier(CityEdge edge, int tick) {
        List<TrafficEvent> edgeJams = jamsByEdge.get(edge.getId());
        if (edgeJams == null || edgeJams.isEmpty()) {
            return 1.0;
        }
        double mult = 1.0;
        for (TrafficEvent jam : edgeJams) {
            if (tick >= jam.startTick() && tick <= jam.endTick()) {
                mult = Math.max(mult, Math.max(1.0, jam.multiplier()));
            }
        }
        return mult;
    }
}
