package com.factorysim.part1;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Crate;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * [M1-2.1] Multi-key cargo sorting: Merge Sort O(N log N) vs. Counting/LSD Radix Sort O(N + K).
 * Sort order: (zoneId ASC, popularityClass DESC, size DESC, expiryTick ASC).
 */
public class CargoSorter {
    public static final Comparator<Crate> CRATE_ORDER = Comparator
            .comparingInt(Crate::zoneId)
            .thenComparing(Comparator.comparingInt(Crate::popularityClass).reversed())
            .thenComparing(Comparator.comparingInt(Crate::size).reversed())
            .thenComparingInt(Crate::expiryTick);

    public List<Crate> mergeSort(List<Crate> input, StatsCounter stats) {
        // TODO [M1-2.1]: Replace with student-implemented stable Merge Sort counting stats.comparisons
        List<Crate> copy = new ArrayList<>(input);
        copy.sort((a, b) -> {
            stats.comparisons++;
            return CRATE_ORDER.compare(a, b);
        });
        return copy;
    }

    public List<Crate> countingRadixSort(List<Crate> input, StatsCounter stats) {
        // TODO [M1-2.1]: Implement multi-pass stable Counting/Radix Sort for bounded integer keys
        return mergeSort(input, stats);
    }
}
