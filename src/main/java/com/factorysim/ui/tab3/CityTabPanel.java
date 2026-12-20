package com.factorysim.ui.tab3;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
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
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;

/**
 * [M3-Week5] Complete Tab 3 workspace:
 * Mini-City Routing with live traffic jams, road closures, tram phase shifts,
 * algorithm/sequencer comparison, and real-time Part3Validator evidence.
 */
public class CityTabPanel extends JPanel {
    private final CityMapCanvas mapCanvas = new CityMapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();

    private final KpiCardPanel travelTimeCard = new KpiCardPanel("Proposed vs. Static Time", "--");
    private final KpiCardPanel nodesExpandedCard = new KpiCardPanel("Nodes Expanded (Last Plan)", "--");
    private final KpiCardPanel cacheStatsCard = new KpiCardPanel("Route Cache (Hits / Misses)", "0 / 0");
    private final KpiCardPanel deliveredCard = new KpiCardPanel("Delivered Orders", "0");
    private final KpiCardPanel replanCard = new KpiCardPanel("Last Replan Latency", "--");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();

    private final Part3Validator validator = new Part3Validator();
    private final StatsCounter stats = new StatsCounter();

    private CityGraph cityGraph;
    private CityRoutingEngineImpl engine;
    private int standaloneTick = 0;
    private int incidentSeq = 1;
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

        JComboBox<TdTspSolver.RoutingMode> routingCombo = new JComboBox<>(TdTspSolver.RoutingMode.values());
        routingCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        routingCombo.setMaximumSize(new Dimension(270, 28));
        routingCombo.addActionListener(e -> {
            if (engine != null) {
                engine.setRoutingMode((TdTspSolver.RoutingMode) routingCombo.getSelectedItem());
                eventLog.appendLine("Routing mode -> " + routingCombo.getSelectedItem());
            }
        });

        JComboBox<TdTspSolver.SequencerMode> seqCombo = new JComboBox<>(TdTspSolver.SequencerMode.values());
        seqCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        seqCombo.setMaximumSize(new Dimension(270, 28));
        seqCombo.addActionListener(e -> {
            if (engine != null) {
                engine.setSequencerMode((TdTspSolver.SequencerMode) seqCombo.getSelectedItem());
                eventLog.appendLine("Sequencer mode -> " + seqCombo.getSelectedItem());
            }
        });

        JButton playBtn = makeBtn("Play / Pause City Sim");
        playBtn.addActionListener(e -> togglePlay());

        JButton step1Btn = makeBtn("Step +1 Tick");
        step1Btn.addActionListener(e -> advanceTicks(1));

        JButton step10Btn = makeBtn("Advance +10 Ticks");
        step10Btn.addActionListener(e -> advanceTicks(10));

        JButton jamBtn = makeBtn("Inject Traffic Jam (3.0x)");
        jamBtn.addActionListener(e -> injectIncident(TrafficEvent.TrafficEventType.JAM));

        JButton closeBtn = makeBtn("Inject Road Closure");
        closeBtn.addActionListener(e -> injectIncident(TrafficEvent.TrafficEventType.CLOSURE));

        JButton tramShiftBtn = makeBtn("Shift Tram Timetable (+4)");
        tramShiftBtn.addActionListener(e -> injectIncident(TrafficEvent.TrafficEventType.TRAM_SHIFT));

        controls.add(loadBtn);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Routing Algorithm:"));
        controls.add(routingCombo);
        controls.add(Box.createVerticalStrut(4));
        controls.add(new JLabel("Multi-Stop Sequencer:"));
        controls.add(seqCombo);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Playback:"));
        controls.add(playBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(step1Btn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(step10Btn);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Live Disruptions:"));
        controls.add(jamBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(closeBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(tramShiftBtn);

        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.SOUTH);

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

        playTimer = new Timer(180, e -> advanceTicks(1));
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

        cityGraph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        engine = new CityRoutingEngineImpl(cityGraph);
        mapCanvas.setEngine(engine);

        List<Trip> trips = Part2FixtureLoader.loadTrips(
                "/scenarios/demo_small/trips_sample.json",
                "/scenarios/demo_small/orders_sample.json",
                cityGraph.getDepotNodeId()
        );
        for (Trip t : trips) {
            Route route = engine.planTrip(t, 0, stats);
            engine.dispatchVehicle(t, route, 0);
            eventLog.appendLine("Dispatched " + t.tripId() + " (" + t.assignedOrders().size()
                    + " stops, ETA=" + route.totalTravelTicks() + " ticks)");
        }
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
            engine.stepVehicles(standaloneTick);
            if (engine.getActiveDispatches().isEmpty() && playTimer.isRunning()) {
                playTimer.stop();
                eventLog.appendLine("t=" + standaloneTick + " | All vehicles returned to depot.");
                break;
            }
        }
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void injectIncident(TrafficEvent.TrafficEventType type) {
        if (engine == null || cityGraph == null) {
            loadStandaloneDemo();
        }
        int edgeId = cityGraph.getEdges().keySet().iterator().next();
        String tramId = cityGraph.getTramLines().isEmpty() ? null : cityGraph.getTramLines().get(0).lineId();
        double mult = (type == TrafficEvent.TrafficEventType.JAM) ? 3.0
                : (type == TrafficEvent.TrafficEventType.TRAM_SHIFT ? 4.0 : 1.0);

        TrafficEvent ev = new TrafficEvent(
                "UI-" + type + "-" + (incidentSeq++),
                type,
                type == TrafficEvent.TrafficEventType.TRAM_SHIFT ? -1 : edgeId,
                type == TrafficEvent.TrafficEventType.TRAM_SHIFT ? tramId : null,
                mult,
                standaloneTick,
                standaloneTick + 80
        );
        var rep = engine.applyEvent(ev, standaloneTick, stats);
        replanCard.setValue(String.format("%.2f ms (%d vans)", rep.replanLatencyMs(), rep.affectedVehicles()));
        eventLog.appendLine(String.format("t=%03d | %s -> replanned %d van(s) in %.2f ms",
                standaloneTick, ev.eventId(), rep.affectedVehicles(), rep.replanLatencyMs()));
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void refreshEvidence() {
        if (engine == null) return;
        travelTimeCard.setValue(engine.getCumulativeProposedTime() + " vs. " + engine.getCumulativeStaticTime() + " ticks");
        nodesExpandedCard.setValue(String.valueOf(stats.nodesExpanded));
        cacheStatsCard.setValue(stats.cacheHits + " / " + stats.cacheMisses);
        deliveredCard.setValue(String.valueOf(engine.getDeliveredOrders().size()));

        ValidationReport report = validator.verifyEngineState(engine, standaloneTick);
        validatorBadge.update(report);
    }

    public void stepFromTopBar() {
        advanceTicks(1);
    }

    public void resetFromTopBar() {
        loadStandaloneDemo();
    }

    public void setAlgorithmModeFromTopBar(boolean proposed) {
        if (engine != null) {
            engine.setRoutingMode(proposed ? TdTspSolver.RoutingMode.TD_ASTAR : TdTspSolver.RoutingMode.STATIC_BASELINE);
            engine.setSequencerMode(proposed ? TdTspSolver.SequencerMode.NN_TWO_OPT : TdTspSolver.SequencerMode.NEAREST_FIRST);
            eventLog.appendLine("TopBar mode -> " + (proposed ? "Proposed (TD-A* + 2-Opt)" : "Baseline (Static Dijkstra)"));
        }
    }
}
