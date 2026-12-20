#!/usr/bin/env python3
"""
Unified Benchmark CSV -> Report PNG Chart Plotter (Parts 1, 2 & 3 — Figs 6.1 to 6.9)
Reads standardized CSVs from benchmarks/results/ and exports publication-ready PNG figures.
Usage:
    python benchmarks/plot_charts.py
"""
import csv
from collections import defaultdict
from pathlib import Path

try:
    import matplotlib.pyplot as plt
except ImportError:
    plt = None

RESULTS_DIR = Path(__file__).parent / "results"


def load_all_rows():
    csv_files = sorted(RESULTS_DIR.glob("*.csv"))
    if not csv_files:
        print(f"No CSV files found in {RESULTS_DIR}. Run --benchmark first.")
        return []
    dedup = {}
    for path in csv_files:
        with path.open("r", encoding="utf-8", newline="") as f:
            rows = list(csv.DictReader(f))
        print(f"Loaded {len(rows)} benchmark rows from {path.name}")
        for r in rows:
            if not r.get("module") or not r.get("algorithm") or not r.get("input_size"):
                continue
            key = (r["module"], r["algorithm"], r["input_size"], r.get("seed", "42"))
            dedup[key] = r
    return list(dedup.values())


def plot_part1_charts(rows):
    sort_rows = [r for r in rows if r.get("module") == "P1-Sort"]
    pack_rows = [r for r in rows if r.get("module") == "P1-Pack"]

    if sort_rows:
        by_algo = defaultdict(list)
        for r in sort_rows:
            by_algo[r["algorithm"]].append(r)
        fig, ax = plt.subplots(figsize=(7.5, 4.3))
        for algo, label, color in [
            ("MergeSort", "Merge Sort O(N log N)", "#D97706"),
            ("CountingRadixSort", "Counting/Radix Sort O(N + K)", "#0F766E"),
        ]:
            pts = sorted(by_algo.get(algo, []), key=lambda x: int(x["input_size"]))
            if pts:
                ax.plot([int(p["input_size"]) for p in pts], [float(p["wall_time_ms"]) for p in pts],
                        marker="o", linewidth=2, label=label, color=color)
        ax.set_xscale("log")
        ax.set_title("Part 1 (Fig 6.1): Cargo Sorting Scaling — Merge vs. Radix Sort")
        ax.set_xlabel("Number of Crates N (log scale)")
        ax.set_ylabel("Wall Time (ms)")
        ax.grid(True, linestyle="--", alpha=0.4)
        ax.legend()
        fig.tight_layout()
        out = RESULTS_DIR / "fig6_part1_sorting.png"
        fig.savefig(out, dpi=200)
        plt.close(fig)
        print(f"Saved {out}")

    if pack_rows:
        by_algo = defaultdict(list)
        for r in pack_rows:
            by_algo[r["algorithm"]].append(r)
        fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(11, 4.4))
        for algo, label, color in [
            ("FIRST_FIT", "First-Fit Baseline O(NS)", "#EF4444"),
            ("BEST_FIT_TREEMAP", "Best-Fit TreeMap O(N log S)", "#0F766E"),
            ("CLOSEST_SEGTREE", "Closest Segment Tree O(N log S)", "#2563EB"),
        ]:
            pts = sorted(by_algo.get(algo, []), key=lambda x: int(x["input_size"]))
            if pts:
                xs = [int(p["input_size"]) for p in pts]
                ax1.plot(xs, [float(p["quality_metric"]) for p in pts], marker="o", linewidth=2, label=label, color=color)
                ax2.plot(xs, [max(1.0, float(p["op_count"])) for p in pts], marker="s", linewidth=2, label=label, color=color)
        ax1.set_title("Part 1 (Fig 6.2): Popularity-Weighted Pick Distance")
        ax1.set_xlabel("Crates Placed (N)")
        ax1.set_ylabel("Weighted Distance (lower is better)")
        ax1.grid(True, linestyle="--", alpha=0.4)
        ax1.legend()

        ax2.set_yscale("log")
        ax2.set_title("Part 1 (Fig 6.3): Shelf Scans / Tree Queries (log)")
        ax2.set_xlabel("Crates Placed (N)")
        ax2.set_ylabel("Operations Count (log scale)")
        ax2.grid(True, linestyle="--", alpha=0.4)
        ax2.legend()
        fig.tight_layout()
        out = RESULTS_DIR / "fig6_part1_packing.png"
        fig.savefig(out, dpi=200)
        plt.close(fig)
        print(f"Saved {out}")


def plot_part2_charts(rows):
    tour_rows = [r for r in rows if r.get("module") == "part2_tour"]
    scale_rows = [r for r in rows if r.get("module") == "part2_scale"]
    knap_rows = [r for r in rows if r.get("module") == "part2_knapsack"]
    lifo_rows = [r for r in rows if r.get("module") == "part2_lifo"]

    if tour_rows:
        by_algo = defaultdict(list)
        for r in tour_rows:
            by_algo[r["algorithm"]].append(r)
        fig, ax = plt.subplots(figsize=(7.5, 4.3))
        for algo, label, color, ls in [
            ("SShape_Baseline", "S-Shape Traversal (Baseline)", "#EF4444", ":"),
            ("AStar_NN_2Opt", "A* + NN + 2-Opt (Proposed)", "#D97706", "-"),
            ("HeldKarp_Exact", "Held-Karp Exact DP (Oracle)", "#10B981", "--"),
        ]:
            pts = sorted(by_algo.get(algo, []), key=lambda x: int(x["input_size"]))
            if pts:
                ax.plot([int(p["input_size"]) for p in pts], [float(p["quality_metric"]) for p in pts],
                        marker="o", linestyle=ls, linewidth=2, label=label, color=color)
        ax.set_title("Part 2 (Fig 6.4): Pick Tour Walk Steps (2-Opt vs. Held-Karp vs. S-Shape)")
        ax.set_xlabel("Number of Pick Stops (k)")
        ax.set_ylabel("Closed Tour Walking Steps (lower is better)")
        ax.grid(True, linestyle="--", alpha=0.4)
        ax.legend()
        fig.tight_layout()
        out = RESULTS_DIR / "fig6_part2_tour_optimality.png"
        fig.savefig(out, dpi=200)
        plt.close(fig)
        print(f"Saved {out}")

    if scale_rows:
        by_algo = defaultdict(list)
        for r in scale_rows:
            by_algo[r["algorithm"]].append(r)
        prop = sorted(by_algo.get("ZoneBatch_AStar_2Opt", []), key=lambda x: int(x["input_size"]))
        base = sorted(by_algo.get("RoundRobin_SShape", []), key=lambda x: int(x["input_size"]))
        if prop and base:
            fig, ax = plt.subplots(figsize=(7.5, 4.3))
            labels = [f"S={p['input_size']}" for p in prop]
            xs = list(range(len(labels)))
            w = 0.36
            ax.bar([i - w / 2 for i in xs], [float(p["quality_metric"]) for p in prop],
                   width=w, label="Zone Batch + A* + 2-Opt (Proposed)", color="#D97706")
            ax.bar([i + w / 2 for i in xs], [float(p["quality_metric"]) for p in base],
                   width=w, label="Round-Robin + S-Shape (Baseline)", color="#64748B")
            ax.set_xticks(xs)
            ax.set_xticklabels(labels)
            ax.set_ylabel("Total Multi-Picker Walk Steps")
            ax.set_title("Part 2 (Fig 6.5): Multi-Picker Scaling Across Warehouse Sizes")
            ax.grid(True, axis="y", linestyle="--", alpha=0.4)
            ax.legend()
            fig.tight_layout()
            out = RESULTS_DIR / "fig6_part2_warehouse_scaling.png"
            fig.savefig(out, dpi=200)
            plt.close(fig)
            print(f"Saved {out}")

    if knap_rows or lifo_rows:
        fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(11, 4.4))
        if knap_rows:
            by_k = defaultdict(list)
            for r in knap_rows:
                by_k[r["algorithm"]].append(r)
            dp_pts = sorted(by_k.get("DualCap_Knapsack_DP", []), key=lambda x: int(x["input_size"]))
            gr_pts = sorted(by_k.get("DualCap_Greedy", []), key=lambda x: int(x["input_size"]))
            if dp_pts and gr_pts:
                xs = list(range(len(dp_pts)))
                w = 0.36
                ax1.bar([i - w / 2 for i in xs], [float(p["quality_metric"]) for p in dp_pts],
                        width=w, label="2D Knapsack DP (Exact)", color="#0F766E")
                ax1.bar([i + w / 2 for i in xs], [float(p["quality_metric"]) for p in gr_pts],
                        width=w, label="2D Greedy Ratio (Baseline)", color="#F59E0B")
                ax1.set_xticks(xs)
                ax1.set_xticklabels([f"n={p['input_size']}" for p in dp_pts])
                ax1.set_ylabel("Total Priority Value Loaded")
                ax1.set_title("Part 2 (Fig 6.6a): Dual-Cap Knapsack DP vs. Greedy")
                ax1.grid(True, axis="y", linestyle="--", alpha=0.4)
                ax1.legend()

        if lifo_rows:
            by_l = defaultdict(list)
            for r in lifo_rows:
                by_l[r["algorithm"]].append(r)
            lifo_pts = sorted(by_l.get("LIFO_Reverse_Stack", []), key=lambda x: int(x["input_size"]))
            ord_pts = sorted(by_l.get("OrderID_Baseline", []), key=lambda x: int(x["input_size"]))
            if lifo_pts and ord_pts:
                ms = [int(p["input_size"]) for p in lifo_pts]
                ax2.plot(ms, [float(p["quality_metric"]) for p in lifo_pts],
                         marker="o", linewidth=2, label="LIFO Reverse Stack (Proposed: 0)", color="#10B981")
                ax2.plot(ms, [float(p["quality_metric"]) for p in ord_pts],
                         marker="s", linewidth=2, label="Order-ID Loading (Baseline)", color="#EF4444")
                ax2.set_xlabel("Orders per Van (m)")
                ax2.set_ylabel("Unloading Rehandles")
                ax2.set_title("Part 2 (Fig 6.6b): Van Unloading Rehandles")
                ax2.grid(True, linestyle="--", alpha=0.4)
                ax2.legend()

        fig.tight_layout()
        out = RESULTS_DIR / "fig6_part2_knapsack_lifo.png"
        fig.savefig(out, dpi=200)
        plt.close(fig)
        print(f"Saved {out}")


def plot_part3_charts(rows):
    routing_rows = [r for r in rows if r.get("module") == "Part3_Routing"]
    tsp_rows = [r for r in rows if r.get("module") == "Part3_TSP"]

    if routing_rows:
        by_algo = defaultdict(list)
        for r in routing_rows:
            by_algo[r["algorithm"]].append(r)

        fig, (ax1, ax2) = plt.subplots(1, 2, figsize=(11, 4.5))
        for algo, label, color in [
            ("TD_ASTAR", "TD-A* (Proposed)", "#5B21B6"),
            ("TD_DIJKSTRA", "TD-Dijkstra (Uninformed)", "#0F766E"),
            ("STATIC_BASELINE", "Static Dijkstra Baseline", "#D97706"),
        ]:
            pts = sorted(by_algo.get(algo, []), key=lambda x: int(x["input_size"]))
            if not pts:
                continue
            xs = [int(p["input_size"]) for p in pts]
            nodes = [float(p["op_count"]) for p in pts]
            p95 = [float(p["p95_ms"]) for p in pts]
            ax1.plot(xs, nodes, marker="o", label=label, color=color, linewidth=2)
            ax2.plot(xs, p95, marker="s", label=label, color=color, linewidth=2)

        ax1.set_xscale("log")
        ax1.set_yscale("log")
        ax1.set_title("Part 3 (Fig 6.7a): Nodes Expanded vs. City Graph Size |V|")
        ax1.set_xlabel("City Intersections |V| (log scale)")
        ax1.set_ylabel("Total Nodes Expanded (log scale)")
        ax1.grid(True, linestyle="--", alpha=0.4)
        ax1.legend()

        ax2.set_xscale("log")
        ax2.set_title("Part 3 (Fig 6.7b): p95 Query Latency vs. City Graph Size |V|")
        ax2.set_xlabel("City Intersections |V| (log scale)")
        ax2.set_ylabel("p95 Latency (ms)")
        ax2.grid(True, linestyle="--", alpha=0.4)
        ax2.legend()

        fig.tight_layout()
        out1 = RESULTS_DIR / "fig6_part3_scaling.png"
        fig.savefig(out1, dpi=200)
        plt.close(fig)
        print(f"Saved {out1}")

        astar_pts = sorted(by_algo.get("TD_ASTAR", []), key=lambda x: int(x["input_size"]))
        static_pts = sorted(by_algo.get("STATIC_BASELINE", []), key=lambda x: int(x["input_size"]))
        if astar_pts and static_pts:
            fig, ax = plt.subplots(figsize=(7.5, 4.3))
            labels = [f"V={p['input_size']}" for p in astar_pts]
            x = range(len(labels))
            w = 0.36
            ax.bar([i - w / 2 for i in x], [float(p["quality_metric"]) for p in astar_pts],
                   width=w, label="TD-A* (Traffic + Tram Aware)", color="#5B21B6")
            ax.bar([i + w / 2 for i in x], [float(p["quality_metric"]) for p in static_pts],
                   width=w, label="Static Dijkstra (Blind to Jams/Trams)", color="#EF4444")
            ax.set_xticks(list(x))
            ax.set_xticklabels(labels)
            ax.set_ylabel("Mean Real Simulated Travel Time (ticks)")
            ax.set_title("Part 3 (Fig 6.8): Real Delivery Travel Time under Live Jams & Trams")
            ax.grid(True, axis="y", linestyle="--", alpha=0.4)
            ax.legend()
            fig.tight_layout()
            out2 = RESULTS_DIR / "fig6_part3_travel_time.png"
            fig.savefig(out2, dpi=200)
            plt.close(fig)
            print(f"Saved {out2}")

    if tsp_rows:
        by_seq = defaultdict(list)
        for r in tsp_rows:
            by_seq[r["algorithm"]].append(r)
        heur_pts = sorted(by_seq.get("TD_NN_TWO_OPT", []), key=lambda x: int(x["input_size"]))
        hk_pts = sorted(by_seq.get("HELD_KARP_EXACT", []), key=lambda x: int(x["input_size"]))
        if heur_pts and hk_pts:
            fig, ax = plt.subplots(figsize=(7.5, 4.3))
            ks = [int(p["input_size"]) for p in heur_pts]
            ax.plot(ks, [float(p["quality_metric"]) for p in heur_pts],
                    marker="o", label="TD-NN + 2-Opt (Heuristic)", color="#2563EB", linewidth=2)
            ax.plot(ks, [float(p["quality_metric"]) for p in hk_pts],
                    marker="^", linestyle="--", label="Held-Karp Exact DP (Oracle)", color="#10B981", linewidth=2)
            ax.set_title("Part 3 (Fig 6.9): Multi-Stop Tour Completion Time (2-Opt vs. Held-Karp)")
            ax.set_xlabel("Number of Delivery Stops (k)")
            ax.set_ylabel("Closed Tour Completion Time (ticks)")
            ax.grid(True, linestyle="--", alpha=0.4)
            ax.legend()
            fig.tight_layout()
            out3 = RESULTS_DIR / "fig6_part3_tsp_optimality.png"
            fig.savefig(out3, dpi=200)
            plt.close(fig)
            print(f"Saved {out3}")


def main() -> None:
    if plt is None:
        print("matplotlib is not installed. Run: pip install matplotlib")
        return
    rows = load_all_rows()
    if rows:
        plot_part1_charts(rows)
        plot_part2_charts(rows)
        plot_part3_charts(rows)


if __name__ == "__main__":
    main()
