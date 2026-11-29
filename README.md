# Smart Factory-to-City Logistics Simulator (DSA Final Project)

A tick-based, 3-stage Data Structures & Algorithms simulator built in **Java SE 21 + Java Swing/Java2D + Apache Maven** with zero external DSA or routing libraries.

## Quickstart

```bash
# 1. Run all unit tests & validators, and build the executable Fat JAR
mvn clean test package

# 2. Launch the 1440x860 desktop GUI
java -jar target/factory-sim-1.0.jar

# 3. Run seeded headless benchmarks (writes CSVs to benchmarks/results/)
java -jar target/factory-sim-1.0.jar --benchmark --seed 42
```

## Team Ownership & Package Map

| Member | Primary Package(s) | Core Algorithmic Scope |
| :--- | :--- | :--- |
| **Member 1** | `core/`, `part1/`, `ui/MainFrame`, `ui/tab1/`, `ui/tab4/` | Shared clock & event Min-Heap, Merge vs. Counting/Radix Sort, BFS dock distance map, Min-Heap slotting, TreeMap/Segment Tree Best-Fit, SKU index, GUI shell & integration |
| **Member 2** | `part2/`, `ui/tab2/` | Deadline Min-Heap intake, atomic reservation, multi-picker A\* + NN + 2-Opt (+ Held–Karp DP oracle), Angular Sweep + 0/1 Knapsack DP, LIFO Stack car loading (0 rehandles), warehouse validator |
| **Member 3** | `part3/`, `ui/tab3/`, `benchmarks/plot_charts.py` | Directed city graph, FIFO-safe traffic & periodic tram cost model, TD-Dijkstra, TD-A\*, TD-TSP (2-Opt + Held–Karp), versioned route cache replanner, arrival-time validator & charts |

## Git Workflow
- `main`: Protected; must always compile and pass `mvn test`.
- `dev`: Integration branch; merge via PR with 1 peer review.
- `feat/m1-*`, `feat/m2-*`, `feat/m3-*`: Short-lived feature branches.
- Milestone tags: `v0.1-contracts`, `v0.2-core-algos`, `v0.3-e2e-smoke`, `v0.4-benchmarks`, `v1.0-freeze`.
