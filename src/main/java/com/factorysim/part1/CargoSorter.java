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

    /**
     * From-scratch top-down stable Merge Sort counting exact element comparisons in StatsCounter.
     */
    public List<Crate> mergeSort(List<Crate> input, StatsCounter stats) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        int n = input.size();
        Crate[] arr = input.toArray(new Crate[0]);
        Crate[] aux = new Crate[n];
        mergeSortRecursive(arr, aux, 0, n - 1, stats);

        List<Crate> result = new ArrayList<>(n);
        for (Crate c : arr) {
            result.add(c);
        }
        return result;
    }

    private void mergeSortRecursive(Crate[] arr, Crate[] aux, int left, int right, StatsCounter stats) {
        if (left >= right) return;
        int mid = left + ((right - left) >>> 1);
        mergeSortRecursive(arr, aux, left, mid, stats);
        mergeSortRecursive(arr, aux, mid + 1, right, stats);
        merge(arr, aux, left, mid, right, stats);
    }

    private void merge(Crate[] arr, Crate[] aux, int left, int mid, int right, StatsCounter stats) {
        System.arraycopy(arr, left, aux, left, right - left + 1);
        int i = left;
        int j = mid + 1;
        int k = left;

        while (i <= mid && j <= right) {
            if (stats != null) stats.comparisons++;
            // <= 0 preserves stability (left element wins on exact tie)
            if (CRATE_ORDER.compare(aux[i], aux[j]) <= 0) {
                arr[k++] = aux[i++];
            } else {
                arr[k++] = aux[j++];
            }
        }
        while (i <= mid) {
            arr[k++] = aux[i++];
        }
        while (j <= right) {
            arr[k++] = aux[j++];
        }
    }

    /**
     * Multi-pass stable LSD Counting / Radix Sort exploiting bounded integer keys:
     * Pass 1 (least significant): expiryTick ASC (radix-256 LSD passes over non-negative ticks)
     * Pass 2: size DESC
     * Pass 3: popularityClass DESC
     * Pass 4 (most significant): zoneId ASC
     */
    public List<Crate> countingRadixSort(List<Crate> input, StatsCounter stats) {
        if (input == null || input.isEmpty()) {
            return List.of();
        }
        int n = input.size();
        Crate[] arr = input.toArray(new Crate[0]);
        Crate[] out = new Crate[n];

        // 1. Sort by expiryTick ASC using LSD base-256 passes
        int maxExpiry = 0;
        int minSize = Integer.MAX_VALUE, maxSize = Integer.MIN_VALUE;
        int minPop = Integer.MAX_VALUE, maxPop = Integer.MIN_VALUE;
        int minZone = Integer.MAX_VALUE, maxZone = Integer.MIN_VALUE;

        for (Crate c : arr) {
            int exp = Math.max(0, c.expiryTick());
            if (exp > maxExpiry) maxExpiry = exp;
            if (c.size() < minSize) minSize = c.size();
            if (c.size() > maxSize) maxSize = c.size();
            if (c.popularityClass() < minPop) minPop = c.popularityClass();
            if (c.popularityClass() > maxPop) maxPop = c.popularityClass();
            if (c.zoneId() < minZone) minZone = c.zoneId();
            if (c.zoneId() > maxZone) maxZone = c.zoneId();
        }

        // Guard against pathological unbounded key ranges (fall back to Merge Sort if K >> N)
        long totalRange = (long) (maxSize - minSize + 1)
                + (long) (maxPop - minPop + 1)
                + (long) (maxZone - minZone + 1);
        if (totalRange > 2_000_000L) {
            return mergeSort(input, stats);
        }

        // Pass 1: expiryTick ASC (base-256 LSD radix sort)
        int shift = 0;
        while ((maxExpiry >>> shift) > 0) {
            int[] count = new int[256];
            for (Crate c : arr) {
                int bucket = (Math.max(0, c.expiryTick()) >>> shift) & 0xFF;
                count[bucket]++;
            }
            for (int b = 1; b < 256; b++) {
                count[b] += count[b - 1];
            }
            for (int i = n - 1; i >= 0; i--) {
                int bucket = (Math.max(0, arr[i].expiryTick()) >>> shift) & 0xFF;
                out[--count[bucket]] = arr[i];
            }
            Crate[] tmp = arr;
            arr = out;
            out = tmp;
            shift += 8;
        }

        final int _ef_maxSize_1 = maxSize;
        // Pass 2: size DESC -> map key to (maxSize - c.size())
        arr = countingPass(arr, out, minSize, maxSize, c -> _ef_maxSize_1 - c.size());
        if (arr == out) out = new Crate[n];

        final int _ef_maxPop_2 = maxPop;
        // Pass 3: popularityClass DESC -> map key to (maxPop - c.popularityClass())
        arr = countingPass(arr, out, minPop, maxPop, c -> _ef_maxPop_2 - c.popularityClass());
        if (arr == out) out = new Crate[n];

        final int _ef_minZone_3 = minZone;
        // Pass 4: zoneId ASC -> map key to (c.zoneId() - minZone)
        arr = countingPass(arr, out, minZone, maxZone, c -> c.zoneId() - _ef_minZone_3);

        List<Crate> result = new ArrayList<>(n);
        for (Crate c : arr) {
            result.add(c);
        }
        return result;
    }

    @FunctionalInterface
    private interface KeyMapper {
        int key(Crate c);
    }

    private Crate[] countingPass(Crate[] arr, Crate[] out, int minVal, int maxVal, KeyMapper mapper) {
        int range = maxVal - minVal + 1;
        if (range <= 1) return arr;

        int[] count = new int[range];
        for (Crate c : arr) {
            count[mapper.key(c)]++;
        }
        for (int i = 1; i < range; i++) {
            count[i] += count[i - 1];
        }
        // Iterate backwards to guarantee stability
        for (int i = arr.length - 1; i >= 0; i--) {
            int k = mapper.key(arr[i]);
            out[--count[k]] = arr[i];
        }
        return out;
    }
}
