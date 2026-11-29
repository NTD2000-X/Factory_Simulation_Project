package com.factorysim.core.metrics;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Shared operation counter injected into Parts 1, 2, and 3 for objective benchmarking. */
public class StatsCounter {
    public long comparisons = 0;
    public long heapPops = 0;
    public long treeQueries = 0;
    public long shelvesScanned = 0;
    public long nodesExpanded = 0;
    public long dpStates = 0;
    public long cacheHits = 0;
    public long cacheMisses = 0;
    public long rehandles = 0;
    private final List<Double> queryLatenciesMs = new ArrayList<>();

    public void recordLatencyMs(double ms) {
        queryLatenciesMs.add(ms);
    }

    public double percentileMs(double p) {
        if (queryLatenciesMs.isEmpty()) return 0.0;
        List<Double> sorted = new ArrayList<>(queryLatenciesMs);
        Collections.sort(sorted);
        int idx = (int) Math.min(sorted.size() - 1, Math.floor((p / 100.0) * sorted.size()));
        return sorted.get(idx);
    }

    public void reset() {
        comparisons = heapPops = treeQueries = shelvesScanned = 0;
        nodesExpanded = dpStates = cacheHits = cacheMisses = rehandles = 0;
        queryLatenciesMs.clear();
    }
}
