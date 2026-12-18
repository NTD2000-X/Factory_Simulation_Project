package com.factorysim.part3;

import com.factorysim.core.model.TramLine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * [M3-1.2 / M3-3.1] Deterministic periodic tram crossing wait evaluator with live TRAM_SHIFT support.
 * Deduplicates TramLines by lineId (prevents 7x-8x shift bug) and supports shared crossings (e.g. node #110).
 */
public class TramSchedule {
    private final Map<String, TramLine> linesById = new LinkedHashMap<>();
    private final Map<Integer, List<TramLine>> crossingsByNode = new HashMap<>();
    private final Map<Integer, TramLine> crossingToTram = new HashMap<>();
    private final Map<String, Integer> extraPhaseShiftByLine = new HashMap<>();

    public TramSchedule(List<TramLine> lines) {
        if (lines != null) {
            for (TramLine line : lines) {
                linesById.put(line.lineId(), line);
                for (int nodeId : line.crossingNodes()) {
                    crossingsByNode.computeIfAbsent(nodeId, k -> new ArrayList<>()).add(line);
                    crossingToTram.putIfAbsent(nodeId, line);
                }
            }
        }
    }

    /** Shifts a tram line's timetable phase by deltaTicks (applied exactly once per unique line). */
    public void shiftTimetable(String tramLineId, int deltaTicks) {
        if (tramLineId == null || tramLineId.isBlank()) {
            for (String lineId : linesById.keySet()) {
                extraPhaseShiftByLine.merge(lineId, deltaTicks, Integer::sum);
            }
        } else {
            extraPhaseShiftByLine.merge(tramLineId, deltaTicks, Integer::sum);
        }
    }

    public int effectivePhaseOffset(TramLine line) {
        return line.phaseOffsetTicks() + extraPhaseShiftByLine.getOrDefault(line.lineId(), 0);
    }

    /** Returns wait ticks required at nodeId when arriving at arrivalTick (FIFO-safe across shared crossings). */
    public int tramWaitTicks(int nodeId, int arrivalTick) {
        List<TramLine> lines = crossingsByNode.get(nodeId);
        if (lines == null || lines.isEmpty()) return 0;

        int t = arrivalTick;
        for (int iter = 0; iter < 8; iter++) {
            int maxWait = 0;
            for (TramLine line : lines) {
                if (line.periodTicks() <= 0) continue;
                int phase = effectivePhaseOffset(line);
                int rem = Math.floorMod(t - phase, line.periodTicks());
                if (rem < line.blockDurationTicks()) {
                    maxWait = Math.max(maxWait, line.blockDurationTicks() - rem);
                }
            }
            if (maxWait == 0) break;
            t += maxWait;
        }
        return t - arrivalTick;
    }

    /** Returns true if any tram is actively blocking nodeId at tick. */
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
