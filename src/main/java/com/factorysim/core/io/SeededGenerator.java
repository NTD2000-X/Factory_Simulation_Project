package com.factorysim.core.io;

import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** Single source of seeded randomness for 100% reproducible demos and benchmarks. */
public class SeededGenerator {
    private static final String[] ZONE_PREFIXES = {"A", "B", "C", "D"};
    private final long seed;
    private final Random random;

    public SeededGenerator(long seed) {
        this.seed = seed;
        this.random = new Random(seed);
    }

    public long getSeed() { return seed; }
    public Random random() { return random; }

    /** Generates a deterministic synthetic list of N crates across 4 zones (0..3). */
    public List<Crate> generateCrates(int count, int arrivalTick, int maxCrateSize) {
        return generateCrates("GEN", count, arrivalTick, maxCrateSize);
    }

    /** Generates a deterministic synthetic list of N crates with a batch-unique ID prefix. */
    public List<Crate> generateCrates(String idPrefix, int count, int arrivalTick, int maxCrateSize) {
        String prefix = (idPrefix == null || idPrefix.isBlank()) ? "GEN" : idPrefix;
        List<Crate> crates = new ArrayList<>(count);
        int boundedMax = Math.max(1, maxCrateSize);
        for (int i = 0; i < count; i++) {
            int zoneId = random.nextInt(4);
            int skuNum = 1 + random.nextInt(12);
            String sku = String.format("SKU-%s%02d", ZONE_PREFIXES[zoneId], skuNum);
            int size = 1 + random.nextInt(boundedMax);
            int weight = size * 3;
            int popularityClass = 1 + random.nextInt(5); // 1..5
            int expiryTick = arrivalTick + 100 + random.nextInt(900);
            String crateId = String.format("%s-C%06d", prefix, i + 1);
            crates.add(new Crate(crateId, sku, size, weight, zoneId, popularityClass, expiryTick, arrivalTick));
        }
        return crates;
    }

    public CargoBatch generateCargoBatch(String batchId, String truckId, int arrivalTick, int count, int maxCrateSize) {
        return new CargoBatch(batchId, truckId, arrivalTick, generateCrates(batchId, count, arrivalTick, maxCrateSize));
    }

    /** Generates a scalable synthetic warehouse grid with S shelf slots for scaling experiments. */
    public WarehouseGrid generateSyntheticWarehouse(int shelfCount, int maxSlotCap) {
        int cols = 24;
        int aislePairs = Math.max(4, (shelfCount + 11) / 12);
        int rows = aislePairs * 2 + 4;
        GridPos dockPos = new GridPos(rows - 2, cols / 2);

        Set<GridPos> walls = new HashSet<>();
        for (int c = 0; c < cols; c++) {
            walls.add(new GridPos(0, c));
            walls.add(new GridPos(rows - 1, c));
        }
        for (int r = 0; r < rows; r++) {
            walls.add(new GridPos(r, 0));
            walls.add(new GridPos(r, cols - 1));
        }

        List<ShelfSlot> shelves = new ArrayList<>(shelfCount);
        int[] shelfCols = {2, 3, 5, 6, 8, 9, 14, 15, 17, 18, 20, 21};
        int created = 0;
        for (int pair = 0; pair < aislePairs && created < shelfCount; pair++) {
            int shelfRow = 2 + pair * 2;
            int accessRow = shelfRow + 1;
            for (int c : shelfCols) {
                if (created >= shelfCount) break;
                int zoneId = (pair + (c / 6)) % 4;
                String slotId = String.format("S-%04d", created + 1);
                shelves.add(new ShelfSlot(slotId, new GridPos(shelfRow, c), new GridPos(accessRow, c), zoneId, maxSlotCap));
                created++;
            }
        }
        return new WarehouseGrid(rows, cols, dockPos, walls, shelves);
    }
}
