package com.factorysim.part3;

import com.factorysim.core.model.RouteLeg;

import java.util.HashMap;
import java.util.Map;

/** [M3-4.1] Route cache tagged with graphEventVersion for O(1) reuse when incidents don't affect a leg. */
public class VersionedRouteCache {
    private record Key(int from, int to, int departBucket) {}
    private record Entry(RouteLeg leg, int graphVersion) {}

    private final Map<Key, Entry> cache = new HashMap<>();

    public RouteLeg getIfValid(int from, int to, int departTick, int currentVersion) {
        Entry e = cache.get(new Key(from, to, departTick));
        return (e != null && e.graphVersion() == currentVersion) ? e.leg() : null;
    }

    public void put(int from, int to, int departTick, int currentVersion, RouteLeg leg) {
        cache.put(new Key(from, to, departTick), new Entry(leg, currentVersion));
    }

    public void clear() { cache.clear(); }
}
