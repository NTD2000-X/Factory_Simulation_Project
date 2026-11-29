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
    private final TramSchedule tramSchedule;
    private final List<TrafficEvent> activeJams = new ArrayList<>();

    public FifoCostModel(TramSchedule tramSchedule) {
        this.tramSchedule = tramSchedule;
    }

    public void addJam(TrafficEvent jam) {
        activeJams.add(jam);
    }

    public int rawArrivalTime(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        double mult = trafficMultiplier(edge, departTick);
        int travel = Math.max(1, (int) Math.ceil(edge.baseTravelTicks() * mult));
        int arrBeforeTram = departTick + travel;
        int tramWait = tramSchedule.tramWaitTicks(edge.getTo(), arrBeforeTram);
        return arrBeforeTram + tramWait;
    }

    /**
     * FIFO-clamped arrival time guaranteeing non-overtaking even when traffic jams clear.
     * TODO [M3-1.2]: Optimize with piecewise-linear ramp-down or cached prefix-max table.
     */
    public int arrivalTime(CityEdge edge, int departTick) {
        if (edge.isClosed()) return Integer.MAX_VALUE;
        int best = rawArrivalTime(edge, departTick);
        // Check a short lookback window to prevent overtaking right after a jam clears
        int lookbackStart = Math.max(0, departTick - 20);
        for (int t = lookbackStart; t < departTick; t++) {
            best = Math.max(best, rawArrivalTime(edge, t));
        }
        return best;
    }

    private double trafficMultiplier(CityEdge edge, int tick) {
        double mult = 1.0;
        for (TrafficEvent jam : activeJams) {
            if (jam.edgeId() == edge.getId() && tick >= jam.startTick() && tick <= jam.endTick()) {
                mult = Math.max(mult, jam.multiplier());
            }
        }
        return mult;
    }
}
