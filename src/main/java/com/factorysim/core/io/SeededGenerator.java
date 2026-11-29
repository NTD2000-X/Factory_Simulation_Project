package com.factorysim.core.io;

import java.util.Random;

/** Single source of seeded randomness for 100% reproducible demos and benchmarks. */
public class SeededGenerator {
    private final long seed;
    private final Random random;

    public SeededGenerator(long seed) {
        this.seed = seed;
        this.random = new Random(seed);
    }

    public long getSeed() { return seed; }
    public Random random() { return random; }
    // TODO [M1-1.4]: Add synthetic cargo/order/city stress generators for 1k..1M scales.
}
