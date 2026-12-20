package com.factorysim.part3;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.TramLine;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * [M3-4.2] Seeded Part 3 Scaling & Optimality Benchmark Suite.
 * Benchmarks:
 *  1. Point-to-point routing across V = {200, 1000, 5000, 20000}: TD-A* vs TD-Dijkstra vs Static Baseline
 *  2. Multi-stop TD-TSP across k = {4, 6, 8, 10, 12}: TD-NN+2-Opt vs Held-Karp Exact DP
 *  3. Dynamic mid-trip replan latency under live jams and road closures
 */
public class Part3BenchmarkSuite {
    private static final int[] GRAPH_SIZES = {200, 1000, 5000, 20000};
    private static final int[] TSP_STOP_COUNTS = {4, 6, 8, 10, 12};

    public record BenchmarkRow(
            String module,
            String algorithm,
            int inputSize,
            long seed,
            double wallTimeMs,
            double p50Ms,
            double p95Ms,
            long opCount,
            double qualityMetric,
            double baselineGapPct,
            boolean validatorPass
    ) {
        public String toCsvLine() {
            return String.format(
                    Locale.US,
                    "%s,%s,%d,%d,%.3f,%.3f,%.3f,%d,%.2f,%.2f,%b",
                    module, algorithm, inputSize, seed,
                    wallTimeMs, p50Ms, p95Ms, opCount,
                    qualityMetric, baselineGapPct, validatorPass
            );
        }
    }

    public List<BenchmarkRow> runAll(long seed) {
        return runAll(seed, false);
    }

    public List<BenchmarkRow> runAll(long seed, boolean fastSmokeMode) {
        List<BenchmarkRow> rows = new ArrayList<>();
        int[] graphSizes = fastSmokeMode ? new int[]{200, 1000} : GRAPH_SIZES;
        int[] tspSizes = fastSmokeMode ? new int[]{4, 6} : TSP_STOP_COUNTS;
        Part3Validator validator = new Part3Validator();

        // 1. Point-to-point scaling across V = 200 .. 20,000
        for (int vTarget : graphSizes) {
            Random rng = new Random(seed + vTarget);
            CityGraph graph = generateSyntheticCity(vTarget, rng);
            int actualV = graph.getNodes().size();
            FifoCostModel costModel = new FifoCostModel(new TramSchedule(graph.getTramLines()));
            injectSyntheticIncidents(graph, costModel, rng);

            int queryPairs = fastSmokeMode ? 10 : ((actualV >= 20000) ? 15 : 30);
            List<int[]> queries = new ArrayList<>(queryPairs);
            for (int q = 0; q < queryPairs; q++) {
                int from = rng.nextInt(actualV);
                int to = rng.nextInt(actualV);
                if (from == to) to = (to + 1) % actualV;
                int depart = rng.nextInt(120);
                queries.add(new int[]{from, to, depart});
            }

            TdAStarSolver aStar = new TdAStarSolver();
            TdDijkstraSolver dijkstra = new TdDijkstraSolver();
            StaticDijkstraBaseline staticBase = new StaticDijkstraBaseline();

            // Warmup
            aStar.solve(graph, costModel, queries.get(0)[0], queries.get(0)[1], queries.get(0)[2], null);

            StatsCounter aStarStats = new StatsCounter();
            long aStarTravelSum = 0;
            long t0 = System.nanoTime();
            for (int[] q : queries) {
                long qs = System.nanoTime();
                RouteLeg leg = aStar.solve(graph, costModel, q[0], q[1], q[2], aStarStats);
                aStarStats.recordLatencyMs((System.nanoTime() - qs) / 1_000_000.0);
                if (leg.arriveTick() < Integer.MAX_VALUE) {
                    aStarTravelSum += (leg.arriveTick() - q[2]);
                }
            }
            double aStarWallMs = (System.nanoTime() - t0) / 1_000_000.0;

            StatsCounter dijkStats = new StatsCounter();
            long dijkTravelSum = 0;
            t0 = System.nanoTime();
            for (int[] q : queries) {
                long qs = System.nanoTime();
                RouteLeg leg = dijkstra.solve(graph, costModel, q[0], q[1], q[2], dijkStats);
                dijkStats.recordLatencyMs((System.nanoTime() - qs) / 1_000_000.0);
                if (leg.arriveTick() < Integer.MAX_VALUE) {
                    dijkTravelSum += (leg.arriveTick() - q[2]);
                }
            }
            double dijkWallMs = (System.nanoTime() - t0) / 1_000_000.0;

            StatsCounter staticStats = new StatsCounter();
            long staticRealTravelSum = 0;
            t0 = System.nanoTime();
            for (int[] q : queries) {
                long qs = System.nanoTime();
                RouteLeg sLeg = staticBase.planStaticRoute(graph, q[0], q[1], q[2], staticStats);
                staticStats.recordLatencyMs((System.nanoTime() - qs) / 1_000_000.0);
                staticRealTravelSum += replayPathRealTicks(graph, costModel, sLeg.nodePath(), q[2]);
            }
            double staticWallMs = (System.nanoTime() - t0) / 1_000_000.0;

            ValidationReport fifoReport = validator.verifyFifo(graph, costModel, 250);
            boolean pass = fifoReport.isValid() && (aStarTravelSum == dijkTravelSum);

            double avgAStarTravel = (double) aStarTravelSum / queryPairs;
            double avgStaticTravel = (double) staticRealTravelSum / queryPairs;
            double savingsVsStatic = avgStaticTravel > 0
                    ? (100.0 * (avgStaticTravel - avgAStarTravel) / avgStaticTravel)
                    : 0.0;
            double nodePruningPct = dijkStats.nodesExpanded > 0
                    ? (100.0 * (dijkStats.nodesExpanded - aStarStats.nodesExpanded) / dijkStats.nodesExpanded)
                    : 0.0;

            rows.add(new BenchmarkRow(
                    "Part3_Routing", "TD_ASTAR", actualV, seed,
                    aStarWallMs, aStarStats.percentileMs(50), aStarStats.percentileMs(95),
                    aStarStats.nodesExpanded, avgAStarTravel, savingsVsStatic, pass
            ));
            rows.add(new BenchmarkRow(
                    "Part3_Routing", "TD_DIJKSTRA", actualV, seed,
                    dijkWallMs, dijkStats.percentileMs(50), dijkStats.percentileMs(95),
                    dijkStats.nodesExpanded, (double) dijkTravelSum / queryPairs, -nodePruningPct, pass
            ));
            rows.add(new BenchmarkRow(
                    "Part3_Routing", "STATIC_BASELINE", actualV, seed,
                    staticWallMs, staticStats.percentileMs(50), staticStats.percentileMs(95),
                    staticStats.nodesExpanded, avgStaticTravel, 0.0, fifoReport.isValid()
            ));
        }

        // 2. Multi-stop TD-TSP Optimality Gap (TD-NN + 2-Opt vs Held-Karp Exact DP) on V = 1000
        Random tspRng = new Random(seed + 9999L);
        CityGraph tspGraph = generateSyntheticCity(fastSmokeMode ? 200 : 1000, tspRng);
        FifoCostModel tspCost = new FifoCostModel(new TramSchedule(tspGraph.getTramLines()));
        injectSyntheticIncidents(tspGraph, tspCost, tspRng);
        TdTspSolver tspSolver = new TdTspSolver();

        for (int k : tspSizes) {
            List<Order> orders = new ArrayList<>(k);
            for (int i = 0; i < k; i++) {
                int dest = 1 + tspRng.nextInt(tspGraph.getNodes().size() - 1);
                orders.add(new Order("ORD-BM-" + k + "-" + i, 0, 600, dest, 100.0, 4, 3, List.of()));
            }

            StatsCounter heurStats = new StatsCounter();
            long t0 = System.nanoTime();
            List<Order> heurSeq = tspSolver.sequenceStopsHeuristic(
                    tspGraph, tspCost, tspGraph.getDepotNodeId(), orders, 10,
                    TdTspSolver.RoutingMode.TD_ASTAR, TdTspSolver.SequencerMode.NN_TWO_OPT, heurStats
            );
            double heurMs = (System.nanoTime() - t0) / 1_000_000.0;
            int heurTicks = computeClosedTourTicks(tspGraph, tspCost, heurSeq, 10);

            StatsCounter hkStats = new StatsCounter();
            t0 = System.nanoTime();
            List<Order> hkSeq = tspSolver.sequenceStopsHeldKarpExact(
                    tspGraph, tspCost, tspGraph.getDepotNodeId(), orders, 10,
                    TdTspSolver.RoutingMode.TD_ASTAR, hkStats
            );
            double hkMs = (System.nanoTime() - t0) / 1_000_000.0;
            int hkTicks = computeClosedTourTicks(tspGraph, tspCost, hkSeq, 10);

            double gapPct = hkTicks > 0 ? (100.0 * (heurTicks - hkTicks) / hkTicks) : 0.0;
            boolean validTsp = hkTicks <= heurTicks;

            rows.add(new BenchmarkRow(
                    "Part3_TSP", "TD_NN_TWO_OPT", k, seed,
                    heurMs, heurMs, heurMs, heurStats.nodesExpanded, heurTicks, gapPct, validTsp
            ));
            rows.add(new BenchmarkRow(
                    "Part3_TSP", "HELD_KARP_EXACT", k, seed,
                    hkMs, hkMs, hkMs, hkStats.dpStates, hkTicks, 0.0, validTsp
            ));
        }

        // 3. Dynamic Mid-Trip Replan Benchmark on V = 5000
        Random dynRng = new Random(seed + 5000L);
        CityGraph dynGraph = generateSyntheticCity(fastSmokeMode ? 400 : 5000, dynRng);
        CityRoutingEngineImpl engine = new CityRoutingEngineImpl(dynGraph);
        List<Order> dynOrders = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            int dest = 1 + dynRng.nextInt(dynGraph.getNodes().size() - 1);
            dynOrders.add(new Order("DYN-" + i, 0, 800, dest, 120.0, 3, 2, List.of()));
        }
        Trip dynTrip = new Trip("TRIP-DYN", new Vehicle("VAN-BM", 30, 30, 0), dynOrders, 0, 720.0, 18);
        StatsCounter replanStats = new StatsCounter();
        Route initialRoute = engine.planTrip(dynTrip, 0, replanStats);
        engine.dispatchVehicle(dynTrip, initialRoute, 0);
        engine.stepVehicles(1);

        int targetEdgeId = findActiveRouteEdgeId(dynGraph, initialRoute);
        TrafficEvent incident = new TrafficEvent(
                "BM-INC-1", TrafficEvent.TrafficEventType.CLOSURE, targetEdgeId, null, 1.0, 1, 400
        );
        var rep = engine.applyEvent(incident, 1, replanStats);
        ValidationReport stateReport = validator.verifyEngineState(engine, 1);

        rows.add(new BenchmarkRow(
                "Part3_Replan", "VERSIONED_REPLANNER", dynGraph.getNodes().size(), seed,
                rep.replanLatencyMs(), replanStats.percentileMs(50), replanStats.percentileMs(95),
                replanStats.nodesExpanded, rep.affectedVehicles(), 0.0, stateReport.isValid()
        ));

        return rows;
    }

    public void appendToCsv(Path csvFile, long seed) throws IOException {
        List<BenchmarkRow> rows = runAll(seed);
        try (BufferedWriter writer = Files.newBufferedWriter(csvFile, StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            for (BenchmarkRow r : rows) {
                writer.write(r.toCsvLine());
                writer.newLine();
            }
        }
        System.out.println("[Part3BenchmarkSuite] Exported " + rows.size() + " Part 3 benchmark rows.");
    }

    /** Generates a connected directed grid + diagonal arterial city with periodic tram crossings. */
    public static CityGraph generateSyntheticCity(int targetNodes, Random rng) {
        int cols = Math.max(10, (int) Math.round(Math.sqrt(targetNodes * 2.0)));
        int rows = Math.max(10, (int) Math.ceil((double) targetNodes / cols));
        int total = rows * cols;
        double maxSpeed = 15.0;

        int tramCol1 = cols / 3;
        int tramCol2 = (2 * cols) / 3;

        List<CityNode> nodes = new ArrayList<>(total);
        List<Integer> line1Crossings = new ArrayList<>();
        List<Integer> line2Crossings = new ArrayList<>();

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int id = r * cols + c;
                boolean isDepot = (id == 0);
                boolean isTram = (c == tramCol1 || c == tramCol2) && (r > 0 && r < rows - 1);
                if (c == tramCol1 && isTram) line1Crossings.add(id);
                if (c == tramCol2 && isTram) line2Crossings.add(id);
                nodes.add(new CityNode(id, c * 100.0, r * 100.0, isDepot, isTram));
            }
        }

        List<CityEdge> edges = new ArrayList<>(total * 4);
        int edgeId = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int u = r * cols + c;
                boolean arterialRow = (r % 5 == 0);
                boolean arterialCol = (c % 5 == 0);

                if (c + 1 < cols) {
                    int v = r * cols + (c + 1);
                    int rc = arterialRow ? 1 : 2;
                    double spd = rc == 1 ? 15.0 : 10.0;
                    edges.add(new CityEdge(edgeId++, u, v, 100.0, spd, rc));
                    edges.add(new CityEdge(edgeId++, v, u, 100.0, spd, rc));
                }
                if (r + 1 < rows) {
                    int v = (r + 1) * cols + c;
                    int rc = arterialCol ? 1 : 2;
                    double spd = rc == 1 ? 15.0 : 10.0;
                    edges.add(new CityEdge(edgeId++, u, v, 100.0, spd, rc));
                    edges.add(new CityEdge(edgeId++, v, u, 100.0, spd, rc));
                }
                // Sparse diagonal expressway links
                if (r + 1 < rows && c + 1 < cols && rng.nextDouble() < 0.08) {
                    int v = (r + 1) * cols + (c + 1);
                    edges.add(new CityEdge(edgeId++, u, v, 141.4, 15.0, 1));
                    edges.add(new CityEdge(edgeId++, v, u, 141.4, 15.0, 1));
                }
            }
        }

        List<TramLine> trams = List.of(
                new TramLine("TRAM-1", line1Crossings, 20, 3, 6),
                new TramLine("TRAM-2", line2Crossings, 24, 11, 6)
        );
        return new CityGraph(0, maxSpeed, nodes, edges, trams);
    }

    private void injectSyntheticIncidents(CityGraph graph, FifoCostModel costModel, Random rng) {
        int edgeCount = graph.getEdges().size();
        int jamCount = Math.max(8, edgeCount / 25);
        for (int i = 0; i < jamCount; i++) {
            int eid = rng.nextInt(edgeCount);
            double mult = 2.0 + rng.nextDouble() * 2.0;
            costModel.addJam(new TrafficEvent("SYN-JAM-" + i, TrafficEvent.TrafficEventType.JAM, eid, null, mult, 0, 300));
        }
    }

    private int replayPathRealTicks(CityGraph graph, FifoCostModel costModel, List<Integer> path, int departTick) {
        if (path == null || path.size() < 2) return 0;
        int t = departTick;
        for (int i = 0; i + 1 < path.size(); i++) {
            int u = path.get(i);
            int v = path.get(i + 1);
            CityEdge best = null;
            for (CityEdge e : graph.outgoing(u)) {
                if (e.getTo() == v && !e.isClosed()) {
                    if (best == null || e.baseTravelTicks() < best.baseTravelTicks()) {
                        best = e;
                    }
                }
            }
            if (best == null) return 9999;
            t = costModel.arrivalTime(best, t);
        }
        return t - departTick;
    }

    private int computeClosedTourTicks(CityGraph graph, FifoCostModel costModel, List<Order> seq, int startTick) {
        TdAStarSolver solver = new TdAStarSolver();
        int cur = graph.getDepotNodeId();
        int t = startTick;
        for (Order o : seq) {
            RouteLeg leg = solver.solve(graph, costModel, cur, o.getDestNodeId(), t, null);
            if (leg.arriveTick() == Integer.MAX_VALUE) return Integer.MAX_VALUE;
            cur = o.getDestNodeId();
            t = leg.arriveTick();
        }
        RouteLeg ret = solver.solve(graph, costModel, cur, graph.getDepotNodeId(), t, null);
        return ret.arriveTick() == Integer.MAX_VALUE ? Integer.MAX_VALUE : (ret.arriveTick() - startTick);
    }

    private int findActiveRouteEdgeId(CityGraph graph, Route route) {
        for (RouteLeg leg : route.legs()) {
            List<Integer> p = leg.nodePath();
            for (int i = 0; i + 1 < p.size(); i++) {
                int u = p.get(i);
                int v = p.get(i + 1);
                for (CityEdge e : graph.outgoing(u)) {
                    if (e.getTo() == v) return e.getId();
                }
            }
        }
        return 0;
    }
}