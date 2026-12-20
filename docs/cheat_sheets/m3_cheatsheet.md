# Member 3 — 1-Page Q&A Algorithm Cheat Sheet
## Part 3: Mini-City Routing with Traffic & Tram Avoidance

1. **Problem & Constraints:**
   - **Input:** Directed road graph $G=(V,E)$ with edge lengths/speeds, time-dependent traffic events (`JAM`, `CLOSURE`, `REOPEN`, `TRAM_SHIFT`), periodic tram crossings `(period, phase, blockDuration)`, and a batch of assigned orders for a delivery van starting at depot $v_0$ at tick $t_0$.
   - **Objective:** Minimize total route completion tick (including congestion delays and tram crossing waits) while preserving LIFO 0-rehandle unloading order and replanning mid-trip without mid-road teleportation.
   - **Hard Invariant (FIFO / Non-Overtaking):** For every edge $e$ and departure ticks $t_1 < t_2$, $\text{arrival}(e, t_1) \le \text{arrival}(e, t_2)$. Enforced via exact edge-indexed jam-endTick prefix-max clamping in `FifoCostModel`, guaranteeing label-setting optimality for TD-Dijkstra and TD-A\*.

   - **IT013IU Course Alignment:** Directly extends IT013IU **Directed Graphs (Adjacency Lists)**, **Dijkstra's Shortest Path** (Binary Min-Heap Priority Queue), **Hash Tables** (Lab 7: `VersionedRouteCache` & edge-indexed `FifoCostModel`), **LIFO Stack** synchronization, and **Dynamic Programming** (Time-Dependent Held–Karp Bitmask DP).

2. **Chosen Data Structures & Algorithms (and Why):**
   - **Adjacency List + `graphEventVersion` (`CityGraph`, `VersionedRouteCache`):** Sparse road networks ($|E| \approx 4|V|$) use $O(V+E)$ memory; bumping `graphEventVersion` on disruptions enables $O(1)$ cache reuse for unaffected legs and avoids full-graph rebuilds.
   - **Time-Dependent A\* (`TdAStarSolver`):** Priority queue ordered by $f(u) = \text{arr}(u) + \frac{\text{Euclidean}(u, \text{goal})}{V_{\max}}$. Because $V_{\max}$ is the network-wide speed ceiling and tram waits are $\ge 0$, $h(u)$ is strictly admissible and consistent, yielding exact optimal arrival times while pruning ~40–65% of nodes vs. TD-Dijkstra.
   - **TD-TSP (`TdTspSolver`):** Time-Dependent Nearest-Neighbor + timestamp-recomputed 2-Opt for fast runtime ($O(k^2)$ per pass), validated against an exact **Time-Dependent Held–Karp Bitmask DP** oracle ($O(k^2 \cdot 2^k)$ for $k \le 12$).
   - **Anchor-Node Replanner (`DynamicReplanner`):** When an incident hits mid-edge $(u \to v)$, locks `anchorNode = v` at `anchorTick = etaNextNode` so vehicles never teleport backward on a road segment, then re-sequences only undelivered orders and updates the LIFO `Deque<Order>`.

3. **Baseline to Beat:**
   - **Free-Flow Static Dijkstra (`StaticDijkstraBaseline`):** Plans using static `ceil(length / maxSpeed)` while blind to active jams and tram schedules. Under rush-hour jams and tram block windows, TD-A\* cuts real simulated delivery time by ~15–35% and eliminates avoidable tram stalls.

4. **Complexity Summary (Best / Average / Worst / Space):**

| Component | Best Time | Average Time | Worst Time | Space |
| :--- | :--- | :--- | :--- | :--- |
| `FifoCostModel.arrivalTime` | $O(1)$ | $O(|J_e|)$ | $O(|J_e|)$ | $O(J)$ |
| `TdDijkstraSolver` | $O(E + V \log V)$ | $O((V + E)\log V)$ | $O((V + E)\log V)$ | $O(V)$ |
| `TdAStarSolver` | $O(P \log V)$ | $O(V_{\text{exp}} \log V)$ | $O((V + E)\log V)$ | $O(V)$ |
| `TdTspSolver` (NN + 2-Opt) | $O(k^2 \cdot T_{\text{A*}})$ | $O(k^2 \cdot T_{\text{A*}})$ | $O(P_{\max} k^3 \cdot T_{\text{A*}})$ | $O(k^2)$ |
| `TdTspSolver` (Held–Karp DP) | $O(k^2 \cdot 2^k)$ | $O(k^2 \cdot 2^k)$ | $O(k^2 \cdot 2^k + k^2 T_{\text{A*}})$ | $O(k \cdot 2^k)$ |
| `VersionedRouteCache` lookup | $O(1)$ | $O(1)$ | $O(1)$ | $O(Q)$ |

*(Here $|J_e|$ is active jams on edge $e$, $J$ is total active jams, $P$ is shortest-path hops, and $k \le 12$ is trip stops.)*

5. **Worst-Case / Adversarial Input:**
   - **TD-A\*:** A U-shaped dead-end highway pointing straight toward `goal` at $V_{\max}$ that ends in a closed bridge or heavy jam near the destination; $h(u)$ stays small along the trap, forcing TD-A\* to explore the full trap before backtracking (degrading to TD-Dijkstra's $O((V+E)\log V)$).
   - **TD-TSP 2-Opt:** Asymmetrical one-way arterial loops combined with narrow tram-blocking windows where reversing a sub-tour flips traversal direction against one-way edges or shifts arrival ticks directly into tram red-phases.