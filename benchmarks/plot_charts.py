#!/usr/bin/env python3
"""
Member 3 — Benchmark CSV to Report PNG Chart Plotter
Reads standardized CSVs from benchmarks/results/ and exports Part 3 report figures.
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
    all_rows = []
    for path in csv_files:
        with path.open("r", encoding="utf-8", newline="") as f:
            rows = list(csv.DictReader(f))
        print(f"Loaded {len(rows)} benchmark rows from {path.name}")
        all_rows.extend(rows)
    return all_rows


def plot_part3_charts(rows):
    if plt is None:
        print("matplotlib is not installed. Run: pip install matplotlib")
        return

    routing_rows = [r for r in rows if r.get("module") == "Part3_Routing"]
    tsp_rows = [r for r in rows if r.get("module") == "Part3_TSP"]

    # Figure 6.7: Nodes Expanded & p95 Latency Scaling (TD-A* vs TD-Dijkstra)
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
        ax1.set_title("Part 3: Nodes Expanded vs. City Graph Size |V|")
        ax1.set_xlabel("City Intersections |V| (log scale)")
        ax1.set_ylabel("Total Nodes Expanded (log scale)")
        ax1.grid(True, linestyle="--", alpha=0.4)
        ax1.legend()

        ax2.set_xscale("log")
        ax2.set_title("Part 3: p95 Query Latency vs. City Graph Size |V|")
        ax2.set_xlabel("City Intersections |V| (log scale)")
        ax2.set_ylabel("p95 Latency (ms)")
        ax2.grid(True, linestyle="--", alpha=0.4)
        ax2.legend()

        fig.tight_layout()
        out1 = RESULTS_DIR / "fig6_part3_scaling.png"
        fig.savefig(out1, dpi=200)
        plt.close(fig)
        print(f"Saved {out1}")

        # Figure 6.8: Real Simulated Travel Time (TD-A* vs Static Baseline)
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
            ax.set_title("Part 3: Real Delivery Travel Time under Live Jams & Trams")
            ax.grid(True, axis="y", linestyle="--", alpha=0.4)
            ax.legend()
            fig.tight_layout()
            out2 = RESULTS_DIR / "fig6_part3_travel_time.png"
            fig.savefig(out2, dpi=200)
            plt.close(fig)
            print(f"Saved {out2}")

    # Figure 6.9: TD-TSP Optimality Gap (TD-NN + 2-Opt vs Held-Karp Exact DP)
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
            ax.set_title("Part 3: Multi-Stop Tour Completion Time (2-Opt vs. Held-Karp)")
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
    rows = load_all_rows()
    if rows:
        plot_part3_charts(rows)


if __name__ == "__main__":
    main()