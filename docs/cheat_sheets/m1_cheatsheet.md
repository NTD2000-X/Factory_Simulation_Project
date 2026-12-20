# Member 1 — 1-Page Q&A Algorithm Cheat Sheet
## Part 1: Cargo Import, Multi-Key Sorting, Shelf Slotting & Shared Core

1. **Problem & Constraints:**
   - **Input:** Stream of inbound `CargoBatch` trucks carrying `Crate` items `(crateId, sku, size, weight, zoneId, popularityClass, expiryTick, arrivalTick)`; 2D warehouse grid $G_W = (R \times C)$ with walls, dispatch dock, and $S$ zoned `ShelfSlot` units with `maxCapacity`; discrete simulation event stream.
   - **Objectives:** Sort crates deterministically by `(zoneId ASC, popularityClass DESC, size DESC, expiryTick ASC)` so high-popularity crates receive shelves closest to the dispatch dock (minimizing popularity-weighted pick distance $\sum \text{pop}(c) \cdot d_{\text{dock}}(\text{slot})$) while maximizing shelf utilization and supporting $O(1)$ average SKU lookup for Part 2.
   - **Hard Invariants (verified independently by `Part1Validator`):**
     1. **Crate Conservation:** $\text{cratesIn} = \text{cratesShelved} + \text{cratesRejected}$.
     2. **Zone & Capacity Compliance:** Every crate's `zoneId` matches its shelf's `zoneId`; `remainingCapacity >= 0` and `maxCapacity - sum(crate.size) == remainingCapacity`.
     3. **Index Parity & Atomic Reservation:** `InventoryIndex` matches physical shelf contents 1-to-1; `reserveStock()` is strictly all-or-nothing (zero double-reservations across concurrent pickers).
   - **IT013IU Course Alignment:** Directly applies and extends IT013IU **Merge Sort & LSD Radix/Counting Sort** (Labs 5–6), **BFS Shortest Path on Grids** (Graphs), **Binary Min-Heap Priority Queue** (`EventQueue`, `SlotHeapAllocator`, FEFO `InventoryIndex`), **Balanced Search Trees** (Red-Black `TreeMap` in `BestFitTreeIndex` + Max-Capacity Segment Tree), and **Hash Tables** (inverted SKU lookup, Lab 7).

2. **Chosen Data Structures & Algorithms (and Why):**
   - **Discrete Event Engine (`SimClock`, `EventQueue`):** `PriorityQueue<SimEvent>` Min-Heap ordered by `(tick ASC, sequenceId ASC)` ensures 100% deterministic event dispatch in $O(\log E)$.
   - **From-Scratch Merge Sort vs. LSD Counting/Radix Sort (`CargoSorter`):** Stable top-down Merge Sort guarantees $O(N \log N)$ worst-case comparisons for arbitrary keys; multi-pass stable LSD Counting/Radix Sort exploits bounded integer keys (`zoneId`, `popularityClass`, `size`, `expiryTick`) in $O(N + K)$ linear time, with an automatic fallback to Merge Sort if key span $K \gg N$.
   - **Dock Distance Map (`DockDistanceMap`):** Single-source Breadth-First Search (BFS) from the dispatch dock computes exact shortest walking distance to every shelf access tile in $O(R \cdot C)$ and recomputes cleanly whenever an aisle is blocked.
   - **Three $O(\log S)$ Slotting Structures (`BestFitTreeIndex`, `CapacitySegmentTree`, `SlotHeapAllocator`):**
     - `BestFitTreeIndex`: Per-zone `TreeMap<remainingCap, PriorityQueue<ShelfSlot>>` uses `ceilingEntry(size)` to find the tightest-fitting shelf (tie-broken by shortest dock distance) in $O(\log S)$, minimizing wasted shelf fragmentation.
     - `CapacitySegmentTree`: Max-remaining-capacity Segment Tree over shelves sorted by `distanceToDock ASC` queries the closest feasible shelf in guaranteed $O(\log S)$.
     - `SlotHeapAllocator`: Per-zone Min-Heap ordered by `(distanceToDock ASC, slotId ASC)`—optimal for unit-size crates by the Rearrangement Inequality.
   - **FEFO Inverted Index (`InventoryIndex`):** `HashMap<String, PriorityQueue<StockAllocation>>` gives $O(1)$ average SKU lookup with earliest-expiry-first (`FEFO`) ordering and deterministic tie-breaking `(manhattanTo ASC, expiryTick ASC, crateId ASC)`.

3. **Baseline to Beat:**
   - **Arrival-Order First-Fit Linear Scan (`FirstFitBaseline`):** Processes crates in raw arrival order and scans shelves linearly in $O(N \cdot S)$. Proposed Radix Sort + `BestFitTreeIndex` / `CapacitySegmentTree` reduces per-crate shelf queries from $O(S)$ to $O(\log S)$ and cuts popularity-weighted pick distance by ~20–45% by placing fast-moving items near the dock.

4. **Complexity Summary (Best / Average / Worst / Space):**

| Component | Best Time | Average Time | Worst Time | Space |
| :--- | :--- | :--- | :--- | :--- |
| `EventQueue` (push / poll) | $O(1)$ | $O(\log E)$ | $O(\log E)$ | $O(E)$ |
| `CargoSorter.mergeSort` | $O(N \log N)$ | $O(N \log N)$ | $O(N \log N)$ | $O(N)$ |
| `CargoSorter.countingRadixSort` | $O(N + K)$ | $O(d(N + B) + K)$ | $O(N \log N)$ (fallback) | $O(N + K)$ |
| `DockDistanceMap.recompute` (BFS) | $O(R \cdot C)$ | $O(R \cdot C)$ | $O(R \cdot C)$ | $O(R \cdot C)$ |
| `BestFitTreeIndex` / `CapacitySegmentTree` | $O(\log S)$ | $O(\log S)$ | $O(\log S)$ | $O(S)$ |
| `FirstFitBaseline` (per crate) | $O(1)$ | $O(S)$ | $O(S)$ | $O(1)$ |
| `InventoryIndex` lookup / add | $O(1)$ / $O(\log M)$ | $O(1)$ / $O(\log M)$ | $O(M \log M)$ (full sort) | $O(N)$ |

*(Here $N$ = crates, $S$ = shelves, $E$ = scheduled events, $B=256$ radix base, $K$ = bounded key span, $M$ = crates per SKU.)*

5. **Worst-Case / Adversarial Input:**
   - **Counting/Radix Sort:** A single crate with a huge outlier key (e.g., `size = 10^9`) inflates range $K \gg N$; guarded by `totalRange > 2_000_000L` fallback to Merge Sort.
   - **`SlotHeapAllocator`:** When the closest shelves have small leftover capacity (e.g., 1–2 units) and large crates arrive, the heap must pop and re-insert $O(S)$ unsuitable shelves—which is why `CapacitySegmentTree` and `BestFitTreeIndex` strictly dominate on heterogeneous crate sizes.
