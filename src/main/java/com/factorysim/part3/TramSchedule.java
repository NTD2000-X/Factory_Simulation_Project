package com.factorysim.part3;

import com.factorysim.core.model.TramLine;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** [M3-1.2 / M3-3.1] Deterministic periodic tram crossing wait evaluator with live TRAM_SHIFT support. */
public class TramSchedule {
    private final Map<Integer, TramLine> crossingToTram = new HashMap<>();
    private final Map<String, Integer> extraPhaseShiftByLine = new HashMap<>();

    public TramSchedule(List<TramLine> lines) {
        if (lines != null) {
            for (TramLine line : lines) {
                for (int nodeId : line.crossingNodes()) {
                    crossingToTram.put(nodeId, line);
                }
            }
        }
    }

    /** Shifts a tram line's timetable phase by deltaTicks (can be positive or negative). */
    public void shiftTimetable(String tramLineId, int deltaTicks) {
        if (tramLineId == null || tramLineId.isBlank()) {
            for (TramLine line : crossingToTram.values()) {
                extraPhaseShiftByLine.merge(line.lineId(), deltaTicks, Integer::sum);
            }
        } else {
            extraPhaseShiftByLine.merge(tramLineId, deltaTicks, Integer::sum);
        }
    }

    public int effectivePhaseOffset(TramLine line) {
        return line.phaseOffsetTicks() + extraPhaseShiftByLine.getOrDefault(line.lineId(), 0);
    }

    /** Returns wait ticks required at nodeId when arriving at arrivalTick. */
    public int tramWaitTicks(int nodeId, int arrivalTick) {
        TramLine line = crossingToTram.get(nodeId);
        if (line == null || line.periodTicks() <= 0) return 0;
        int phase = effectivePhaseOffset(line);
        int rem = Math.floorMod(arrivalTick - phase, line.periodTicks());
        if (rem < line.blockDurationTicks()) {
            return line.blockDurationTicks() - rem;
        }
        return 0;
    }

    /** Returns true if a tram is actively blocking nodeId at tick. */
    public boolean isBlockedAt(int nodeId, int tick) {
        return tramWaitTicks(nodeId, tick) > 0;
    }

    /** Returns true if a tram will block nodeId within the next warningWindowTicks. */
    public boolean isWarningAt(int nodeId, int tick, int warningWindowTicks) {
        if (isBlockedAt(nodeId, tick)) return false;
        for (int dt = 1; dt <= warningWindowTicks; dt++) {
            if (isBlockedAt(nodeId, tick + dt)) return true;
        }
        return false;
    }

    public TramLine getLineAtCrossing(int nodeId) {
        return crossingToTram.get(nodeId);
    }
}