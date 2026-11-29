package com.factorysim.core.clock;

/** Deterministic discrete simulation clock. Owned by Member 1. */
public class SimClock {
    private int currentTick = 0;

    public int currentTick() {
        return currentTick;
    }

    public int nextTick() {
        return ++currentTick;
    }

    public void reset() {
        currentTick = 0;
    }
}
