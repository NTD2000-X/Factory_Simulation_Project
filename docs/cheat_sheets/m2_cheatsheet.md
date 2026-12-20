# Member 2 — 1-Page Q&A Algorithm Cheat Sheet
## Part 2: Order Intake, Multi-Picker Routing, Knapsack Trip Building & LIFO Loading

1. **Problem & Constraints:**
   - **Input:** Warehouse walkable 4-connected grid $G_W=(R\times C)$ with shelves, walls, and dispatch dock; stream of customer orders (normal + rush) with `(orderId, arrivalTick, deadlineTick, destNodeId, priorityValue, totalWeight, totalVolume, lines)`; $P$ pickers with `carryCap`; delivery fleet with `(weightCap, volumeCap)`.
   - **Objectives:** Minimize total picker walking steps & makespan, maximize loaded priority value per vehicle, and achieve **0 unloading rehandles** at customer stops.
   - **Hard Invariants (verified independently by `Part2Validator`):**
     1. **Atomic Reservation:** Zero partial crate locks on shortage; short orders route to `BackorderQueue` and retry automatically when new trucks arrive from Part 1.
     2. **Exclusive Ownership & Capacity:** Every reserved crate is assigned to at most one picker; `currentLoad <= carryCap` at every tick.
     3. **Physical Legality (Zero Teleportation):** Pickers move at most 1 adjacent walkable tile per tick (Manhattan distance $= 1$), never entering walls, shelves, or blocked aisles.
     4. **Precedence:** Every crate in an order must be physically picked and dropped at the dock before the order becomes `READY_FOR_DISPATCH`.
     5. **Vehicle Limits & LIFO Invariant:** Each trip respects `weightCap` (and `volumeCap` in 2D mode); Proposed reverse-stop stack loading guarantees **0 unloading rehandles**.
   - **IT013IU Course Alignment:** Directly applies and extends IT013IU **Stacks, Queues, Deques & Priority Queues** (Lab 3: LIFO `LifoCarLoader`, Min-Heap `OrderIntakeQueue`, FIFO `BackorderQueue`), **Hash Tables** (Lab 7: symmetric path/distance cache), **Graph BFS & Shortest Path** (Lab 8: BFS oracle vs. A\* with admissible Manhattan heuristic), and **Greedy vs. Dynamic Programming** (1D/2D 0/1 Knapsack DP & Held–Karp Bitmask DP).

2. **Chosen Data Structures & Algorithms (and Why):**
   - **Deadline Min-Heap + Backorder Deque (`OrderIntakeQueue`):** `PriorityQueue<Order>` ordered by `(deadlineTick ASC, arrivalTick ASC, orderId ASC)` guarantees urgent orders reserve scarce stock first in $O(\log O)$, while a two-phase check prevents deadlocks/partial locks.
   - **A\* Pathfinder + Symmetric Pairwise Cache (`WarehousePathfinder`):** 4-connected A\* with admissible & consistent Manhattan heuristic $h(u,v)=|r_u-r_v|+|c_u-c_v|$ guarantees exact shortest aisle paths while pruning ~40–65% of grid expansions vs. BFS. Cache auto-invalidates on aisle blocks.
   - **Zone/Aisle Batching + Least-Loaded Greedy (`PickerAssigner`):** Groups picks by warehouse wing and aisle row before assigning balanced batches, preventing pickers from criss-crossing the entire warehouse.
   - **NN + 2-Opt + Held–Karp Exact Oracle (`PickTourSolver`):** Nearest-Neighbor ($O(k^2)$) + 2-Opt edge reversal ($O(k^2)$/pass) plans fast near-optimal pick tours; **Held–Karp Bitmask DP** ($O(k^2 \cdot 2^k)$, $k \le 12$) certifies exact optimality gaps (typically $0\%$–$3\%$).
   - **Live Disruptions (`FulfillmentEngineImpl`):** Rush orders use **Cheapest Insertion** ($O(k)$ distance lookups) into the active picker chain; blocked aisles trigger **open-chain 2-Opt replanning** from `currentPos -> remainingStops -> dockPos`, freezing completed picks with zero teleportation.
   - **Angular Sweep + 0/1 Knapsack DP (`TripBuilder`):** Sorts ready orders by polar angle $\theta = \operatorname{atan2}(y-y_0, x-x_0)$ around the city depot into geographically compact wedges, then runs exact **1D Knapsack DP** ($O(nW)$) or **2D Dual-Capacity Knapsack DP** ($O(nWV)$) to maximize priority value.
   - **LIFO Stack Car Loader (`LifoCarLoader`):** Handshake Step 2 receives Part 3's ordered delivery route and pushes orders in **reverse stop order** onto `ArrayDeque<Order>`, placing Stop #1 at the rear door so every stop pops in $O(1)$ with **0 rehandles**.

3. **Baselines to Beat:**
   - **Round-Robin + S-Shape Traversal (`SShapeBaseline`):** Traverses every active aisle end-to-end in serpentine order; Proposed Zone Batching + A\* + 2-Opt cuts total walk steps by ~20–45% by taking central cross-aisle shortcuts and avoiding redundant aisle traversals.
   - **Greedy Value/Weight (`selectOrdersGreedyBaseline`):** Fails when high-ratio items leave unusable residual capacity; Knapsack DP achieves $\ge$ Greedy priority value on 100% of inputs (strict wins on tight capacities).
   - **Order-ID Loading (`loadByOrderIdBaseline`):** Ignores city route sequence and incurs $O(m^2)$ worst-case curb rehandles; Proposed LIFO Reverse Stack eliminates 100% of rehandles (always `0`).

4. **Complexity Summary (Best / Average / Worst / Space):**

| Component | Best Time | Average Time | Worst Time | Space |
| :--- | :--- | :--- | :--- | :--- |
| `OrderIntakeQueue` (push/pop) | $O(1)$ | $O(\log O)$ | $O(\log O)$ | $O(O)$ |
| `WarehousePathfinder` (A\*) | $O(d \log V)$ | $O(V_{\text{exp}} \log V)$ | $O(V \log V)$ | $O(V)$ |
| `PickerAssigner` (Zone Batch) | $O(k \log k)$ | $O(k \log k + kP)$ | $O(k \log k + kP)$ | $O(k)$ |
| `PickTourSolver` (NN + 2-Opt) | $O(k^2)$ | $O(k^2)$ | $O(P_{\max} \cdot k^2)$ | $O(k^2)$ |
| `PickTourSolver` (Held–Karp DP) | $O(k^2 2^k)$ | $O(k^2 2^k)$ | $O(k^2 2^k)$ | $O(k \cdot 2^k)$ |
| `TripBuilder` (1D / 2D Knapsack) | $O(nW)$ / $O(nWV)$ | $O(nW)$ / $O(nWV)$ | $O(nW)$ / $O(nWV)$ | $O(nW)$ / $O(nWV)$ |
| `LifoCarLoader` (Reverse Stack) | $O(m)$ | $O(m)$ | $O(m)$ | $O(m)$ |

*(Here $O$ = queued orders, $V = R\cdot C$ grid tiles, $k$ = stops per picker, $P$ = pickers, $n$ = ready orders, $W,V$ = van weight/volume caps, $m$ = stops per van.)*

5. **Worst-Case / Adversarial Input:**
   - **A\* Pathfinder:** A long U-shaped blocked aisle wall directly between picker and target shelf causes Manhattan $h(u,v)$ to underestimate the detour, forcing A\* to expand the entire dead-end pocket (degrading to BFS $O(V)$).
   - **2D Knapsack DP:** Pseudo-polynomial $O(n \cdot W \cdot V)$ degrades in both time and memory if capacities $W, V$ are scaled to very large integers (e.g., grams/milliliters instead of discrete units) without scaling/bucketing.
   - **Held–Karp DP:** Exponential $O(k^2 \cdot 2^k)$ memory/time makes $k > 14$ infeasible; our solver enforces `MAX_HELD_KARP_STOPS = 14` and uses NN + 2-Opt for larger batches.
