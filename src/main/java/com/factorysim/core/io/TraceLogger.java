package com.factorysim.core.io;

import com.factorysim.core.clock.SimEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Records deterministic tick events for GUI trace logs and bug replay. */
public class TraceLogger {
    private final List<String> entries = new ArrayList<>();

    public void record(int tick, SimEvent event) {
        entries.add(String.format("t=%04d | %-14s | seq=%d", tick, event.type(), event.sequenceId()));
    }

    public void log(int tick, String message) {
        entries.add(String.format("t=%04d | %s", tick, message));
    }

    public List<String> getEntries() {
        return Collections.unmodifiableList(entries);
    }

    public void clear() {
        entries.clear();
    }
}
