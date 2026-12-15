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
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;

/** [M3-3.3] 3-panel mini-city routing, traffic jam, and tram avoidance workspace. */
public class CityTabPanel extends JPanel {
    private final CityMapCanvas mapCanvas = new CityMapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();

    private final KpiCardPanel travelTimeCard = new KpiCardPanel("Fleet Travel Time (TD vs Static)", "--");
    private final KpiCardPanel nodesExpandedCard = new KpiCardPanel("Nodes Expanded (TD-A* vs Dijk)", "--");
    private final KpiCardPanel latencyCard = new KpiCardPanel("p95 Query / Replan Latency", "-- ms");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();

    private final Part3Validator validator = new Part3Validator();
    private final StatsCounter stats = new StatsCounter();

    private CityRoutingEngineImpl engine;
    private int standaloneTick = 0;
    private int incidentSeq = 1;

    public CityTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadSampleBtn = new JButton("Load Standalone Sample");
        loadSampleBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        loadSampleBtn.addActionListener(e -> loadStandaloneDemo());

        JComboBox<String> routerCombo = new JComboBox<>(new String[]{
                "Router: TD-A* (Proposed)",
                "Router: TD-Dijkstra",
                "Router: Static Baseline"
        });
        routerCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        routerCombo.setMaximumSize(new Dimension(270, 28));
        routerCombo.addActionListener(e -> {
            if (engine == null) return;
            int idx = routerCombo.getSelectedIndex();
            if (idx == 0) engine.setRoutingMode(TdTspSolver.RoutingMode.TD_ASTAR);
            else if (idx == 1) engine.setRoutingMode(TdTspSolver.RoutingMode.TD_DIJKSTRA);
            else engine.setRoutingMode(TdTspSolver.RoutingMode.STATIC_BASELINE);
            eventLog.appendLine("Switched router -> " + routerCombo.getSelectedItem());
        });

        JComboBox<String> seqCombo = new JComboBox<>(new String[]{
                "Stops: TD-NN + 2-Opt",
                "Stops: TD Nearest-First",
                "Stops: Input Order",
                "Stops: Held-Karp Exact (k<=12)"
        });
        seqCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        seqCombo.setMaximumSize(new Dimension(270, 28));
        seqCombo.addActionListener(e -> {
            if (engine == null) return;
            int idx = seqCombo.getSelectedIndex();
            if (idx == 0) engine.setSequencerMode(TdTspSolver.SequencerMode.NN_TWO_OPT);
            else if (idx == 1) engine.setSequencerMode(TdTspSolver.SequencerMode.NEAREST_FIRST);
            else if (idx == 2) engine.setSequencerMode(TdTspSolver.SequencerMode.INPUT_ORDER);
            else engine.setSequencerMode(TdTspSolver.SequencerMode.HELD_KARP_EXACT);
            eventLog.appendLine("Switched sequencer -> " + seqCombo.getSelectedItem());
        });

        JCheckBox frontierCheck = new JCheckBox("Show Explored A* Frontier", false);
        frontierCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        frontierCheck.addActionListener(e -> mapCanvas.setShowExploredFrontier(frontierCheck.isSelected()));

        JButton stepBtn = new JButton("Step +1 Tick (Standalone)");
        stepBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        stepBtn.addActionListener(e -> stepStandalone(1));

        JButton runBurstBtn = new JButton("Advance +15 Ticks");
        runBurstBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        runBurstBtn.addActionListener(e -> stepStandalone(15));

        JButton jamModeBtn = new JButton("Mode: Click Road to Add Jam");
        jamModeBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        jamModeBtn.addActionListener(e -> {
            mapCanvas.setClickMode(CityMapCanvas.ClickMode.ADD_JAM);
            mapCanvas.repaint();
            eventLog.appendLine("Click any road on map to inject 3.0x Traffic Jam");
        });

        JButton closeModeBtn = new JButton("Mode: Click Road to Close/Reopen");
        closeModeBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        closeModeBtn.addActionListener(e -> {
            mapCanvas.setClickMode(CityMapCanvas.ClickMode.TOGGLE_CLOSURE);
            mapCanvas.repaint();
            eventLog.appendLine("Click any road on map to toggle Road Closure");
        });

        JButton shiftTramBtn = new JButton("Shift Tram Timetable (+4 ticks)");
        shiftTramBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        shiftTramBtn.addActionListener(e -> {
            if (engine == null) return;
            TrafficEvent ev = new TrafficEvent(
                    "TRAM-SHIFT-" + (incidentSeq++),
                    TrafficEvent.TrafficEventType.TRAM_SHIFT,
                    -1, "", 4.0, standaloneTick, standaloneTick + 200
            );
            var report = engine.applyEvent(ev, standaloneTick, stats);
            eventLog.appendLine(String.format("t=%03d TRAM_SHIFT (+4) | replanned=%d vans (%.2f ms)",
                    standaloneTick, report.affectedVehicles(), report.replanLatencyMs()));
            refreshEvidence();
            mapCanvas.repaint();
        });

        JButton resetViewBtn = new JButton("Reset Map Zoom / Pan");
        resetViewBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        resetViewBtn.addActionListener(e -> mapCanvas.resetView());

        controls.add(loadSampleBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Algorithm Selection:"));
        controls.add(routerCombo);
        controls.add(Box.createVerticalStrut(4));
        controls.add(seqCombo);
        controls.add(Box.createVerticalStrut(4));
        controls.add(frontierCheck);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Standalone Playback:"));
        controls.add(stepBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(runBurstBtn);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Live Disruptions:"));
        controls.add(jamModeBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(closeModeBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(shiftTramBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(resetViewBtn);

        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.SOUTH);

        mapCanvas.setEdgeClickListener(this::handleCanvasEdgeClick);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(travelTimeCard);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(nodesExpandedCard);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(latencyCard);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(validatorBadge);

        add(leftDock, BorderLayout.WEST);
        add(mapCanvas, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }

    private void loadStandaloneDemo() {
        stats.reset();
        standaloneTick = 0;
        incidentSeq = 1;

        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        engine = new CityRoutingEngineImpl(graph);
        mapCanvas.setEngine(engine);
        mapCanvas.setCurrentTick(standaloneTick);

        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                graph.getDepotNodeId()
        );

        // Seed a realistic rush-hour jam on arterial edge #104 so TD-A* vs Static Dijkstra shows immediate savings
        TrafficEvent initialJam = new TrafficEvent(
                "JAM-INIT", TrafficEvent.TrafficEventType.JAM, 104, null, 3.2, 0, 250
        );
        engine.applyEvent(initialJam, 0, stats);

        int totalProposedEta = 0;
        int totalStaticEta = 0;

        // Measure TD-A* vs TD-Dijkstra node expansions on the first trip for live KPI evidence
        StatsCounter aStarCounter = new StatsCounter();
        StatsCounter dijkstraCounter = new StatsCounter();

        for (int i = 0; i < trips.size(); i++) {
            Trip trip = trips.get(i);
            Route route = engine.planTrip(trip, standaloneTick, i == 0 ? aStarCounter : stats);
            if (i == 0) {
                engine.setRoutingMode(TdTspSolver.RoutingMode.TD_DIJKSTRA);
                engine.planTrip(trip, standaloneTick, dijkstraCounter);
                engine.setRoutingMode(TdTspSolver.RoutingMode.TD_ASTAR);
            }
            engine.dispatchVehicle(trip, route, standaloneTick);

            totalProposedEta += route.totalTravelTicks();
            int staticReal = engine.evaluateStaticBaselineRealTime(trip, standaloneTick);
            if (staticReal < Integer.MAX_VALUE) {
                totalStaticEta += staticReal;
            }
            eventLog.appendLine(String.format("Dispatched %s (%s) -> %d stops, ETA=%d ticks",
                    trip.tripId(), trip.vehicle().getCarId(), route.orderedStopNodes().size(), route.totalTravelTicks()));
        }

        double pctSaved = (totalStaticEta > 0)
                ? (100.0 * (totalStaticEta - totalProposedEta) / totalStaticEta)
                : 0.0;
        travelTimeCard.setValue(String.format("%d vs %d ticks (%.1f%% faster)", totalProposedEta, totalStaticEta, pctSaved));

        double pruningPct = (dijkstraCounter.nodesExpanded > 0)
                ? (100.0 * (dijkstraCounter.nodesExpanded - aStarCounter.nodesExpanded) / dijkstraCounter.nodesExpanded)
                : 0.0;
        nodesExpandedCard.setValue(String.format("%d vs %d (-%.0f%%)",
                aStarCounter.nodesExpanded, dijkstraCounter.nodesExpanded, pruningPct));

        refreshEvidence();
        mapCanvas.repaint();
    }

    private void stepStandalone(int steps) {
        if (engine == null) {
            loadStandaloneDemo();
            return;
        }
        for (int s = 0; s < steps; s++) {
            standaloneTick++;
            var returned = engine.stepVehicles(standaloneTick);
            for (var v : returned) {
                eventLog.appendLine(String.format("t=%03d | %s returned to Depot!", standaloneTick, v.getCarId()));
            }
        }
        mapCanvas.setCurrentTick(standaloneTick);
        refreshEvidence();
    }

    private void handleCanvasEdgeClick(CityEdge edge) {
        if (engine == null || edge == null) return;
        CityMapCanvas.ClickMode mode = mapCanvas.getClickMode();
        if (mode == CityMapCanvas.ClickMode.ADD_JAM) {
            TrafficEvent jam = new TrafficEvent(
                    "JAM-" + (incidentSeq++),
                    TrafficEvent.TrafficEventType.JAM,
                    edge.getId(),
                    null,
                    3.0,
                    standaloneTick,
                    standaloneTick + 120
            );
            var report = engine.applyEvent(jam, standaloneTick, stats);
            eventLog.appendLine(String.format("t=%03d JAM on Edge #%d (%d->%d) | replanned=%d (%.2f ms)",
                    standaloneTick, edge.getId(), edge.getFrom(), edge.getTo(),
                    report.affectedVehicles(), report.replanLatencyMs()));
        } else if (mode == CityMapCanvas.ClickMode.TOGGLE_CLOSURE) {
            boolean closing = !edge.isClosed();
            TrafficEvent ev = new TrafficEvent(
                    (closing ? "CLOSE-" : "OPEN-") + (incidentSeq++),
                    closing ? TrafficEvent.TrafficEventType.CLOSURE : TrafficEvent.TrafficEventType.REOPEN,
                    edge.getId(),
                    null,
                    1.0,
                    standaloneTick,
                    standaloneTick + 300
            );
            var report = engine.applyEvent(ev, standaloneTick, stats);
            eventLog.appendLine(String.format("t=%03d %s Edge #%d (%d->%d) | replanned=%d (%.2f ms)",
                    standaloneTick, closing ? "CLOSED" : "REOPENED", edge.getId(), edge.getFrom(), edge.getTo(),
                    report.affectedVehicles(), report.replanLatencyMs()));
        }
        refreshEvidence();
        mapCanvas.repaint();
    }

    private void refreshEvidence() {
        if (engine == null) return;
        double p95 = stats.percentileMs(95.0);
        latencyCard.setValue(String.format("p95: %.2f ms (p50: %.2f ms)", p95, stats.percentileMs(50.0)));
        ValidationReport report = validator.verifyEngineState(engine, standaloneTick);
        validatorBadge.update(report);
    }
}