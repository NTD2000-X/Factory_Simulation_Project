package com.factorysim.part3;

import com.factorysim.core.model.RouteLeg;

import java.util.HashMap;
import java.util.Map;

/** [M3-4.1] Route cache tagged with graphEventVersion for O(1) reuse when incidents don't affect a leg. */
public class VersionedRouteCache {
    private record Key(int from, int to, int departTick, TdTspSolver.RoutingMode mode) {}
    private record Entry(RouteLeg leg, int graphVersion) {}

    private final Map<Key, Entry> cache = new HashMap<>();

    public RouteLeg getIfValid(int from, int to, int departTick,
                               TdTspSolver.RoutingMode mode, int currentVersion) {
        Key key = new Key(from, to, departTick, mode);
        Entry e = cache.get(key);
        if (e == null) {
            return null;
        }
        if (e.graphVersion() != currentVersion) {
            cache.remove(key);
            return null;
        }
        return e.leg();
    }

    public void put(int from, int to, int departTick,
                    TdTspSolver.RoutingMode mode, int currentVersion, RouteLeg leg) {
        if (leg != null && leg.arriveTick() < Integer.MAX_VALUE) {
            cache.put(new Key(from, to, departTick, mode), new Entry(leg, currentVersion));
        }
    }

    public int size() {
        return cache.size();
    }

    public void clear() {
        cache.clear();
    }
}