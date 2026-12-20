package com.factorysim.ui.tab3;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.Part3Validator;
import com.factorysim.part3.TdTspSolver;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;

/**
 * [M3] Complete Tab 3 workspace:
 * Mini-City Routing with smart ahead-of-van disruptions, direct click-on-road Jam/Closure,
 * live tram timetable shifts, synced algorithm/sequencer dropdowns, and real-time Part3Validator evidence.
 */
public class CityTabPanel extends JPanel {
    private final CityMapCanvas mapCanvas = new CityMapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();

    private final KpiCardPanel travelTimeCard = new KpiCardPanel("Fleet ETA (Proposed vs Static)", "--");
    private final KpiCardPanel nodesExpandedCard = new KpiCardPanel("Nodes Expanded (A* vs Dijk)", "--");
    private final KpiCardPanel cacheStatsCard = new KpiCardPanel("Route Cache (Hits / Misses)", "0 / 0");
    private final KpiCardPanel deliveredCard = new KpiCardPanel("Delivered Orders / Active Vans", "0 / 0");
    private final KpiCardPanel replanCard = new KpiCardPanel("Last Replan Latency", "--");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();

    private final JComboBox<TdTspSolver.RoutingMode> routingCombo =
            new JComboBox<>(TdTspSolver.RoutingMode.values());
    private final JComboBox<TdTspSolver.SequencerMode> seqCombo =
            new JComboBox<>(TdTspSolver.SequencerMode.values());

    private final Part3Validator validator = new Part3Validator();
    private final StatsCounter stats = new StatsCounter();

    private CityGraph cityGraph;
    private CityRoutingEngineImpl engine;
    private int standaloneTick = 0;
    private int incidentSeq = 1;
    private int lastPlannedProposedEta = 0;
    private int lastPlannedStaticEta = 0;
    private String lastAStarVsDijkText = "--";
    private Timer playTimer;

    public CityTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadBtn = makeBtn("Load demo_small City");
        loadBtn.addActionListener(e -> loadStandaloneDemo());

        routingCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        routingCombo.setMaximumSize(new Dimension(270, 28));
        routingCombo.addActionListener(e -> {
            if (engine != null) {
                TdTspSolver.RoutingMode mode = (TdTspSolver.RoutingMode) routingCombo.getSelectedItem();
                engine.setRoutingMode(mode);
                eventLog.appendLine("Routing mode -> " + mode + " (applies to next plan / replan)");
            }
        });

        seqCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        seqCombo.setMaximumSize(new Dimension(270, 28));
        seqCombo.addActionListener(e -> {
            if (engine != null) {
                TdTspSolver.SequencerMode mode = (TdTspSolver.SequencerMode) seqCombo.getSelectedItem();
                engine.setSequencerMode(mode);
                eventLog.appendLine("Sequencer mode -> " + mode + " (applies to next plan / replan)");
            }
        });

        JCheckBox frontierCheck = new JCheckBox("Show Explored A* Frontier", false);
        frontierCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        frontierCheck.addActionListener(e -> mapCanvas.setShowExploredFrontier(frontierCheck.isSelected()));

        JButton playBtn = makeBtn("Play / Pause City Sim");
        playBtn.addActionListener(e -> togglePlay());

        JButton step1Btn = makeBtn("Step +1 Tick");
        step1Btn.addActionListener(e -> advanceTicks(1));

        JButton step10Btn = makeBtn("Advance +10 Ticks");
        step10Btn.addActionListener(e -> advanceTicks(10));

        JButton jamAheadBtn = makeBtn("Inject Traffic Jam (Ahead of Van)");
        jamAheadBtn.addActionListener(e -> injectSmartAheadIncident(TrafficEvent.TrafficEventType.JAM));

        JButton closeAheadBtn = makeBtn("Inject Road Closure (Ahead of Van)");
        closeAheadBtn.addActionListener(e -> injectSmartAheadIncident(TrafficEvent.TrafficEventType.CLOSURE));

        JButton tramShiftBtn = makeBtn("Shift Tram Timetable (+4)");
        tramShiftBtn.addActionListener(e -> injectTramShift());

        JButton clickJamModeBtn = makeBtn("Map Click: Add 3.5x Jam");
        clickJamModeBtn.addActionListener(e -> {
            mapCanvas.setClickMode(CityMapCanvas.ClickMode.ADD_JAM);
            eventLog.appendLine("Map Click Mode -> Left-click any road to add 3.5x Jam");
        });

        JButton clickCloseModeBtn = makeBtn("Map Click: Close / Reopen Road");
        clickCloseModeBtn.addActionListener(e -> {
            mapCanvas.setClickMode(CityMapCanvas.ClickMode.TOGGLE_CLOSURE);
            eventLog.appendLine("Map Click Mode -> Left-click any road to Close / Reopen");
        });

        JButton resetViewBtn = makeBtn("Reset Map Zoom / Pan");
        resetViewBtn.addActionListener(e -> {
            mapCanvas.setClickMode(CityMapCanvas.ClickMode.INSPECT);
            mapCanvas.resetView();
        });

        controls.add(loadBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Routing Algorithm:"));
        controls.add(routingCombo);
        controls.add(Box.createVerticalStrut(3));
        controls.add(new JLabel("Multi-Stop Sequencer:"));
        controls.add(seqCombo);
        controls.add(Box.createVerticalStrut(3));
        controls.add(frontierCheck);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Playback:"));
        controls.add(playBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(step1Btn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(step10Btn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Live Disruptions (Smart / Click):"));
        controls.add(jamAheadBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(closeAheadBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(tramShiftBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(clickJamModeBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(clickCloseModeBtn);
        controls.add(Box.createVerticalStrut(3));
        controls.add(resetViewBtn);

        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.CENTER);

        mapCanvas.setEdgeClickListener(this::handleCanvasEdgeClick);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(travelTimeCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(nodesExpandedCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(cacheStatsCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(deliveredCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(replanCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(validatorBadge);

        add(leftDock, BorderLayout.WEST);
        add(mapCanvas, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);

        playTimer = new Timer(140, e -> advanceTicks(1));
    }

    private JButton makeBtn(String text) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        return b;
    }

    private void loadStandaloneDemo() {
        if (playTimer.isRunning()) playTimer.stop();
        stats.reset();
        standaloneTick = 0;
        incidentSeq = 1;
        lastPlannedProposedEta = 0;
        lastPlannedStaticEta = 0;

        cityGraph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        engine = new CityRoutingEngineImpl(cityGraph);
        // Apply current dropdown selections instead of ignoring them!
        engine.setRoutingMode((TdTspSolver.RoutingMode) routingCombo.getSelectedItem());
        engine.setSequencerMode((TdTspSolver.SequencerMode) seqCombo.getSelectedItem());

        mapCanvas.setEngine(engine);
        mapCanvas.setCurrentTick(standaloneTick);

        // Seed an initial arterial rush-hour jam on edge #4 (1->2) so Proposed vs Static delta is immediately visible
        engine.applyEvent(new TrafficEvent(
                "JAM-INIT", TrafficEvent.TrafficEventType.JAM, 4, null, 3.2, 0, 260
        ), 0, stats);

        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                cityGraph.getDepotNodeId()
        );

        StatsCounter aStarBench = new StatsCounter();
        StatsCounter dijkBench = new StatsCounter();
        TdTspSolver.RoutingMode selectedMode = engine.getRoutingMode();

        for (int i = 0; i < trips.size(); i++) {
            Trip t = trips.get(i);
            Route route = engine.planTrip(t, 0, stats);
            if (i == 0) {
                engine.setRoutingMode(TdTspSolver.RoutingMode.TD_ASTAR);
                engine.planTrip(t, 0, aStarBench);
                engine.setRoutingMode(TdTspSolver.RoutingMode.TD_DIJKSTRA);
                engine.planTrip(t, 0, dijkBench);
                engine.setRoutingMode(selectedMode);
            }
            engine.dispatchVehicle(t, route, 0);

            if (route.totalTravelTicks() < Integer.MAX_VALUE) {
                lastPlannedProposedEta += route.totalTravelTicks();
            }
            int staticReal = engine.evaluateStaticBaselineRealTime(t, 0);
            if (staticReal < Integer.MAX_VALUE) {
                lastPlannedStaticEta += staticReal;
            }
            eventLog.appendLine(String.format("Dispatched %s (%s) -> %d stops | ETA=%d ticks [%s/%s]",
                    t.tripId(), t.vehicle().getCarId(), route.orderedStopNodes().size(),
                    route.totalTravelTicks(), engine.getRoutingMode(), engine.getSequencerMode()));
        }

        double prunePct = (dijkBench.nodesExpanded > 0)
                ? (100.0 * (dijkBench.nodesExpanded - aStarBench.nodesExpanded) / dijkBench.nodesExpanded)
                : 0.0;
        lastAStarVsDijkText = String.format("%d vs %d (-%.0f%%)",
                aStarBench.nodesExpanded, dijkBench.nodesExpanded, prunePct);

        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void togglePlay() {
        if (engine == null) {
            loadStandaloneDemo();
        }
        if (playTimer.isRunning()) {
            playTimer.stop();
            eventLog.appendLine("t=" + standaloneTick + " | PAUSED");
        } else {
            playTimer.start();
            eventLog.appendLine("t=" + standaloneTick + " | PLAYING");
        }
    }

    private void advanceTicks(int count) {
        if (engine == null) {
            loadStandaloneDemo();
            return;
        }
        for (int i = 0; i < count; i++) {
            standaloneTick++;
            var returned = engine.stepVehicles(standaloneTick);
            for (var v : returned) {
                eventLog.appendLine("t=" + standaloneTick + " | " + v.getCarId() + " returned to Depot!");
            }
            if (engine.getActiveDispatches().isEmpty() && playTimer.isRunning()) {
                playTimer.stop();
                eventLog.appendLine("t=" + standaloneTick + " | All vehicles returned to depot.");
                break;
            }
        }
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    /**
     * Picks an upcoming edge directly ahead of an active moving van (never reusing Edge #0!)
     * so clicking Jam or Road Closure always triggers an immediate, visible detour on the map.
     */
    private void injectSmartAheadIncident(TrafficEvent.TrafficEventType type) {
        if (engine == null || cityGraph == null) {
            loadStandaloneDemo();
        }
        CityEdge targetEdge = findUpcomingActiveEdge(type == TrafficEvent.TrafficEventType.JAM);
        if (targetEdge == null) {
            eventLog.appendLine("t=" + standaloneTick + " | No active van road segment ahead (click Load demo_small City to restart).");
            return;
        }

        double mult = (type == TrafficEvent.TrafficEventType.JAM) ? 3.5 : 1.0;
        TrafficEvent ev = new TrafficEvent(
                "UI-" + type + "-" + (incidentSeq++),
                type,
                targetEdge.getId(),
                null,
                mult,
                standaloneTick,
                standaloneTick + 140
        );
        var rep = engine.applyEvent(ev, standaloneTick, stats);
        mapCanvas.setHighlightedEdgeId(targetEdge.getId());
        replanCard.setValue(String.format("%.2f ms (%d van%s)", rep.replanLatencyMs(),
                rep.affectedVehicles(), rep.affectedVehicles() == 1 ? "" : "s"));
        eventLog.appendLine(String.format("t=%03d | %s on Edge #%d (%d->%d) -> replanned %d van(s) in %.2f ms",
                standaloneTick, type, targetEdge.getId(), targetEdge.getFrom(), targetEdge.getTo(),
                rep.affectedVehicles(), rep.replanLatencyMs()));
        recomputeLivePlannedEtas();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void injectTramShift() {
        if (engine == null || cityGraph == null) {
            loadStandaloneDemo();
        }
        TrafficEvent ev = new TrafficEvent(
                "UI-TRAM-" + (incidentSeq++),
                TrafficEvent.TrafficEventType.TRAM_SHIFT,
                -1,
                "",
                4.0,
                standaloneTick,
                standaloneTick + 200
        );
        var rep = engine.applyEvent(ev, standaloneTick, stats);
        replanCard.setValue(String.format("%.2f ms (%d van%s)", rep.replanLatencyMs(),
                rep.affectedVehicles(), rep.affectedVehicles() == 1 ? "" : "s"));
        eventLog.appendLine(String.format("t=%03d | TRAM_SHIFT (+4 ticks) -> replanned %d van(s) in %.2f ms",
                standaloneTick, rep.affectedVehicles(), rep.replanLatencyMs()));
        recomputeLivePlannedEtas();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void handleCanvasEdgeClick(CityEdge edge) {
        if (engine == null || edge == null) return;
        CityMapCanvas.ClickMode mode = mapCanvas.getClickMode();
        if (mode == CityMapCanvas.ClickMode.ADD_JAM) {
            TrafficEvent jam = new TrafficEvent(
                    "CLICK-JAM-" + (incidentSeq++),
                    TrafficEvent.TrafficEventType.JAM,
                    edge.getId(),
                    null,
                    3.5,
                    standaloneTick,
                    standaloneTick + 140
            );
            var rep = engine.applyEvent(jam, standaloneTick, stats);
            mapCanvas.setHighlightedEdgeId(edge.getId());
            replanCard.setValue(String.format("%.2f ms (%d vans)", rep.replanLatencyMs(), rep.affectedVehicles()));
            eventLog.appendLine(String.format("t=%03d | CLICK JAM Edge #%d (%d->%d) | replanned=%d (%.2f ms)",
                    standaloneTick, edge.getId(), edge.getFrom(), edge.getTo(),
                    rep.affectedVehicles(), rep.replanLatencyMs()));
        } else if (mode == CityMapCanvas.ClickMode.TOGGLE_CLOSURE) {
            boolean closing = !edge.isClosed();
            TrafficEvent ev = new TrafficEvent(
                    (closing ? "CLICK-CLOSE-" : "CLICK-OPEN-") + (incidentSeq++),
                    closing ? TrafficEvent.TrafficEventType.CLOSURE : TrafficEvent.TrafficEventType.REOPEN,
                    edge.getId(),
                    null,
                    1.0,
                    standaloneTick,
                    standaloneTick + 300
            );
            var rep = engine.applyEvent(ev, standaloneTick, stats);
            mapCanvas.setHighlightedEdgeId(edge.getId());
            replanCard.setValue(String.format("%.2f ms (%d vans)", rep.replanLatencyMs(), rep.affectedVehicles()));
            eventLog.appendLine(String.format("t=%03d | CLICK %s Edge #%d (%d->%d) | replanned=%d (%.2f ms)",
                    standaloneTick, closing ? "CLOSE" : "REOPEN", edge.getId(), edge.getFrom(), edge.getTo(),
                    rep.affectedVehicles(), rep.replanLatencyMs()));
        }
        recomputeLivePlannedEtas();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    /** Finds an upcoming edge strictly ahead of an active van's current segment (pathCursor + 1). */
    private CityEdge findUpcomingActiveEdge(boolean preferUnjammed) {
        CityEdge fallback = null;
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            List<Integer> path = d.getFullNodePath();
            int startIdx = Math.min(d.getPathCursor() + 1, Math.max(0, path.size() - 2));
            for (int i = startIdx; i + 1 < path.size(); i++) {
                int u = path.get(i);
                int v = path.get(i + 1);
                for (CityEdge e : cityGraph.outgoing(u)) {
                    if (e.getTo() == v && !e.isClosed()) {
                        if (!preferUnjammed) return e;
                        if (engine.getCostModel().trafficMultiplier(e, standaloneTick) <= 1.2) {
                            return e;
                        }
                        if (fallback == null) fallback = e;
                    }
                }
            }
        }
        return fallback;
    }

    private void recomputeLivePlannedEtas() {
        if (engine == null) return;
        int prop = engine.getCumulativeProposedTime();
        int stat = engine.getCumulativeStaticTime();
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            int rem = d.getRoute().totalTravelTicks();
            if (rem < Integer.MAX_VALUE) {
                prop += d.getTotalSimulatedTicks() + rem;
            }
            int st = engine.evaluateStaticBaselineRealTime(d.getTrip(), d.getTrip().dispatchTick());
            if (st < Integer.MAX_VALUE) {
                stat += st;
            }
        }
        if (prop > 0) lastPlannedProposedEta = prop;
        if (stat > 0) lastPlannedStaticEta = stat;
    }

    private void refreshEvidence() {
        if (engine == null) return;
        int prop = (engine.getCumulativeProposedTime() > 0 && engine.getActiveDispatches().isEmpty())
                ? engine.getCumulativeProposedTime()
                : lastPlannedProposedEta;
        int stat = (engine.getCumulativeStaticTime() > 0 && engine.getActiveDispatches().isEmpty())
                ? engine.getCumulativeStaticTime()
                : lastPlannedStaticEta;
        double savedPct = (stat > 0) ? (100.0 * (stat - prop) / stat) : 0.0;
        travelTimeCard.setValues(
                String.format("%d vs %d ticks", prop, stat),
                String.format("Delta: %.1f%% faster | Tick %d", savedPct, standaloneTick)
        );
        nodesExpandedCard.setValues(lastAStarVsDijkText, "Total expanded: " + stats.nodesExpanded);
        cacheStatsCard.setValues(stats.cacheHits + " / " + stats.cacheMisses,
                "Graph v" + cityGraph.getGraphEventVersion());
        deliveredCard.setValues(
                engine.getDeliveredOrders().size() + " delivered",
                "Active vans: " + engine.getActiveDispatches().size()
        );

        ValidationReport report = validator.verifyEngineState(engine, standaloneTick);
        validatorBadge.update(report);
    }

    // ---- Global TopControlBar hooks (compatible with all MainFrame versions) ----

    public void stepFromTopBar() {
        if (playTimer.isRunning()) playTimer.stop();
        advanceTicks(1);
    }

    public void resetFromTopBar() {
        loadStandaloneDemo();
    }

    public void setAlgorithmModeFromTopBar(boolean proposed) {
        routingCombo.setSelectedItem(proposed
                ? TdTspSolver.RoutingMode.TD_ASTAR
                : TdTspSolver.RoutingMode.STATIC_BASELINE);
        seqCombo.setSelectedItem(proposed
                ? TdTspSolver.SequencerMode.NN_TWO_OPT
                : TdTspSolver.SequencerMode.INPUT_ORDER);
    }

    public void setProposedModeFromTopBar(boolean proposed) {
        setAlgorithmModeFromTopBar(proposed);
    }

    public String getLastValidatorStatus() {
        if (engine == null) return "VALIDATOR: READY";
        ValidationReport r = validator.verifyEngineState(engine, standaloneTick);
        return r.isValid() ? "VALIDATOR: PASS (0)" : "VALIDATOR: FAIL (" + r.getViolations().size() + ")";
    }
}
