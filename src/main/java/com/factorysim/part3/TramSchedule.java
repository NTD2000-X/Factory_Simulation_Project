package com.factorysim.part3;

import com.factorysim.core.model.TramLine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** [M3-1.2] Deterministic periodic tram crossing wait evaluator (inherently FIFO-safe). */
public class TramSchedule {
    private final Map<Integer, TramLine> crossingToTram = new HashMap<>();

    public TramSchedule(List<TramLine> lines) {
        for (TramLine line : lines) {
            for (int nodeId : line.crossingNodes()) {
                crossingToTram.put(nodeId, line);
            }
        }
    }

    /** Returns wait ticks required at nodeId when arriving at arrivalTick. */
    public int tramWaitTicks(int nodeId, int arrivalTick) {
        TramLine line = crossingToTram.get(nodeId);
        if (line == null || line.periodTicks() <= 0) return 0;
        int rem = Math.floorMod(arrivalTick - line.phaseOffsetTicks(), line.periodTicks());
        if (rem < line.blockDurationTicks()) {
            return line.blockDurationTicks() - rem;
        }
        return 0;
    }
}
