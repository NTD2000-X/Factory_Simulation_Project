package com.factorysim.ui.tab3;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.Part3Validator;
import com.factorysim.part3.TdTspSolver;
import com.factorysim.ui.ThemePalette;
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
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.util.List;
import java.util.function.IntConsumer;

/**
 * [M3] Complete Tab 3 workspace:
 *  - Bidirectional street closures & jams (both u->v and v->u updated atomically so vans NEVER drive through red-X roads)
 *  - Prevents closing the exact edge physically beneath a moving van (zero mid-edge contradiction)
 *  - Automatic recovery when a closed road is REOPENED
 *  - Clear highlighted click-mode toggle buttons, honest ETA delta wording, live cache stats & TopBar sync
 */
public class CityTabPanel extends JPanel {
    private final CityMapCanvas mapCanvas = new CityMapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();

    private final KpiCardPanel travelTimeCard = new KpiCardPanel("Fleet ETA (Active vs Static)", "--");
    private final KpiCardPanel nodesExpandedCard = new KpiCardPanel("Nodes Expanded (A* vs Dijk)", "--");
    private final KpiCardPanel cacheStatsCard = new KpiCardPanel("Route Cache (Hits / Misses)", "0 / 0");
    private final KpiCardPanel deliveredCard = new KpiCardPanel("Delivered Orders / Active Vans", "0 / 0");
    private final KpiCardPanel replanCard = new KpiCardPanel("Last Replan Latency", "--");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();

    private final JComboBox<TdTspSolver.RoutingMode> routingCombo =
            new JComboBox<>(TdTspSolver.RoutingMode.values());
    private final JComboBox<TdTspSolver.SequencerMode> seqCombo =
            new JComboBox<>(TdTspSolver.SequencerMode.values());

    private final JButton clickJamModeBtn = new JButton("Map Click: Add 3.5x Jam");
    private final JButton clickCloseModeBtn = new JButton("Map Click: Close / Reopen Road");
    private final JButton playBtn = new JButton("Play / Pause City Sim");

    private final Part3Validator validator = new Part3Validator();
    private final StatsCounter stats = new StatsCounter();

    private CityGraph cityGraph;
    private CityRoutingEngineImpl engine;
    private int standaloneTick = 0;
    private int incidentSeq = 1;
    private int lastPlannedActiveEta = 0;
    private int initialStaticBaselineEta = 0;
    private String lastAStarVsDijkText = "--";
    private Timer playTimer;
    private IntConsumer onTickChanged;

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
                eventLog.appendLine("Routing mode -> " + mode + " (re-click Load or Reset to compare from t=0)");
                refreshEvidence();
            }
        });

        seqCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        seqCombo.setMaximumSize(new Dimension(270, 28));
        seqCombo.addActionListener(e -> {
            if (engine != null) {
                TdTspSolver.SequencerMode mode = (TdTspSolver.SequencerMode) seqCombo.getSelectedItem();
                engine.setSequencerMode(mode);
                eventLog.appendLine("Sequencer mode -> " + mode);
                refreshEvidence();
            }
        });

        JCheckBox frontierCheck = new JCheckBox("Show Explored A* Frontier", false);
        frontierCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        frontierCheck.addActionListener(e -> mapCanvas.setShowExploredFrontier(frontierCheck.isSelected()));

        playBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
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

        clickJamModeBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        clickJamModeBtn.addActionListener(e -> {
            boolean already = mapCanvas.getClickMode() == CityMapCanvas.ClickMode.ADD_JAM;
            setMapClickMode(already ? CityMapCanvas.ClickMode.INSPECT : CityMapCanvas.ClickMode.ADD_JAM);
        });

        clickCloseModeBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        clickCloseModeBtn.addActionListener(e -> {
            boolean already = mapCanvas.getClickMode() == CityMapCanvas.ClickMode.TOGGLE_CLOSURE;
            setMapClickMode(already ? CityMapCanvas.ClickMode.INSPECT : CityMapCanvas.ClickMode.TOGGLE_CLOSURE);
        });

        JButton resetViewBtn = makeBtn("Reset Map Zoom / Pan");
        resetViewBtn.addActionListener(e -> {
            setMapClickMode(CityMapCanvas.ClickMode.INSPECT);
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
        controls.add(new JLabel("Live Disruptions (Both Directions):"));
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

    private void setMapClickMode(CityMapCanvas.ClickMode mode) {
        mapCanvas.setClickMode(mode);
        clickJamModeBtn.setBackground(mode == CityMapCanvas.ClickMode.ADD_JAM ? new Color(0xFEE2E2) : null);
        clickCloseModeBtn.setBackground(mode == CityMapCanvas.ClickMode.TOGGLE_CLOSURE ? new Color(0xFEF3C7) : null);
        clickJamModeBtn.setText(mode == CityMapCanvas.ClickMode.ADD_JAM ? "[ON] Map Click: Add 3.5x Jam" : "Map Click: Add 3.5x Jam");
        clickCloseModeBtn.setText(mode == CityMapCanvas.ClickMode.TOGGLE_CLOSURE ? "[ON] Map Click: Close / Reopen" : "Map Click: Close / Reopen Road");
        eventLog.appendLine("Map Click Mode -> " + mode);
    }

    public void setOnTickChanged(IntConsumer listener) {
        this.onTickChanged = listener;
    }

    private void notifyTick() {
        if (onTickChanged != null) {
            onTickChanged.accept(standaloneTick);
        }
    }

    private void loadStandaloneDemo() {
        if (playTimer.isRunning()) {
            playTimer.stop();
            playBtn.setText("Play / Pause City Sim");
        }
        stats.reset();
        standaloneTick = 0;
        incidentSeq = 1;
        lastPlannedActiveEta = 0;
        initialStaticBaselineEta = 0;

        cityGraph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        engine = new CityRoutingEngineImpl(cityGraph);
        engine.setRoutingMode((TdTspSolver.RoutingMode) routingCombo.getSelectedItem());
        engine.setSequencerMode((TdTspSolver.SequencerMode) seqCombo.getSelectedItem());

        mapCanvas.setEngine(engine);
        mapCanvas.setCurrentTick(standaloneTick);

        // Seed initial bidirectional rush-hour jam on street (1 <-> 2) so Proposed vs Static delta is immediately visible
        CityEdge initEdge = cityGraph.getEdge(4);
        int revId = findReverseEdgeId(initEdge);
        engine.applyStreetEvent(
                new TrafficEvent("JAM-INIT", TrafficEvent.TrafficEventType.JAM, 4, null, 3.2, 0, 260),
                revId, 0, stats
        );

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
                lastPlannedActiveEta += route.totalTravelTicks();
            }
            int staticReal = engine.evaluateStaticBaselineRealTime(t, 0);
            if (staticReal < Integer.MAX_VALUE) {
                initialStaticBaselineEta += staticReal;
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

        notifyTick();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private void togglePlay() {
        if (engine == null) {
            loadStandaloneDemo();
        }
        if (playTimer.isRunning()) {
            playTimer.stop();
            playBtn.setText("Play / Pause City Sim");
            eventLog.appendLine("t=" + standaloneTick + " | PAUSED");
        } else {
            playTimer.start();
            playBtn.setText("Pause City Sim");
            eventLog.appendLine("t=" + standaloneTick + " | PLAYING");
        }
    }

    private void advanceTicks(int count) {
        if (engine == null) {
            loadStandaloneDemo();
            return;
        }
        for (int i = 0; i < count; i++) {
            if (!hasMovableVehicles()) {
                if (playTimer.isRunning()) {
                    playTimer.stop();
                    playBtn.setText("Play / Pause City Sim");
                }
                if (engine.hasStalledVehicles()) {
                    eventLog.appendLine("t=" + standaloneTick + " | PAUSED: Active van boxed in by closures — click a red-X road to reopen!");
                }
                break;
            }
            standaloneTick++;
            var returned = engine.stepVehicles(standaloneTick);
            for (var v : returned) {
                eventLog.appendLine("t=" + standaloneTick + " | " + v.getCarId() + " returned to Depot!");
            }
            if (engine.getActiveDispatches().isEmpty() && playTimer.isRunning()) {
                playTimer.stop();
                playBtn.setText("Play / Pause City Sim");
                eventLog.appendLine("t=" + standaloneTick + " | All vehicles returned to depot.");
                break;
            }
        }
        notifyTick();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    /** Picks an upcoming street directly ahead of an active moving van and disrupts BOTH directions atomically. */
    private void injectSmartAheadIncident(TrafficEvent.TrafficEventType type) {
        if (engine == null || cityGraph == null) {
            loadStandaloneDemo();
        }
        CityEdge targetEdge = findUpcomingActiveEdge(type == TrafficEvent.TrafficEventType.JAM);
        if (targetEdge == null) {
            eventLog.appendLine("t=" + standaloneTick + " | No open road segment ahead of active vans.");
            return;
        }
        applyBidirectionalDisruption(targetEdge, type, "UI");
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
            applyBidirectionalDisruption(edge, TrafficEvent.TrafficEventType.JAM, "CLICK");
        } else if (mode == CityMapCanvas.ClickMode.TOGGLE_CLOSURE) {
            int revId = findReverseEdgeId(edge);
            CityEdge revEdge = (revId >= 0) ? cityGraph.getEdge(revId) : null;
            boolean currentlyClosed = edge.isClosed() || (revEdge != null && revEdge.isClosed());
            TrafficEvent.TrafficEventType type = currentlyClosed
                    ? TrafficEvent.TrafficEventType.REOPEN
                    : TrafficEvent.TrafficEventType.CLOSURE;
            applyBidirectionalDisruption(edge, type, "CLICK");
        }
    }

    private void applyBidirectionalDisruption(CityEdge edge, TrafficEvent.TrafficEventType type, String srcTag) {
        int revId = findReverseEdgeId(edge);

        // Guard: never close a street physically underneath a moving van mid-edge
        if (type == TrafficEvent.TrafficEventType.CLOSURE) {
            String occupant = findMidEdgeOccupant(edge.getFrom(), edge.getTo());
            if (occupant != null) {
                eventLog.appendLine(String.format("t=%03d | Cannot close (%d<->%d) while %s is mid-edge — click ahead!",
                        standaloneTick, edge.getFrom(), edge.getTo(), occupant));
                return;
            }
        }

        double mult = (type == TrafficEvent.TrafficEventType.JAM) ? 3.5 : 1.0;
        TrafficEvent ev = new TrafficEvent(
                srcTag + "-" + type + "-" + (incidentSeq++),
                type,
                edge.getId(),
                null,
                mult,
                standaloneTick,
                standaloneTick + (type == TrafficEvent.TrafficEventType.JAM ? 140 : 300)
        );
        var rep = engine.applyStreetEvent(ev, revId, standaloneTick, stats);
        mapCanvas.setHighlightedEdgeId(edge.getId());
        replanCard.setValue(String.format("%.2f ms (%d van%s)", rep.replanLatencyMs(),
                rep.affectedVehicles(), rep.affectedVehicles() == 1 ? "" : "s"));

        String dir = (revId >= 0) ? "<->" : "->";
        eventLog.appendLine(String.format("t=%03d | %s %s (%d%s%d) -> replanned %d van(s) in %.2f ms",
                standaloneTick, srcTag, type, edge.getFrom(), dir, edge.getTo(),
                rep.affectedVehicles(), rep.replanLatencyMs()));

        if (engine.hasStalledVehicles()) {
            eventLog.appendLine("WARNING: A van is completely boxed in! Click a red-X road to REOPEN a path.");
        }
        recomputeLivePlannedEtas();
        refreshEvidence();
        mapCanvas.setCurrentTick(standaloneTick);
    }

    private String findMidEdgeOccupant(int u, int v) {
        if (engine == null) return null;
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            Vehicle car = d.getTrip().vehicle();
            int cur = car.getCurrentNode();
            int nxt = car.getNextNode();
            if (cur != nxt && ((cur == u && nxt == v) || (cur == v && nxt == u))) {
                return car.getCarId();
            }
        }
        return null;
    }

    private int findReverseEdgeId(CityEdge edge) {
        if (cityGraph == null || edge == null) return -1;
        for (CityEdge rev : cityGraph.outgoing(edge.getTo())) {
            if (rev.getTo() == edge.getFrom()) {
                return rev.getId();
            }
        }
        return -1;
    }

    /** Finds an upcoming open street strictly ahead of an active van (never the occupied mid-edge segment). */
    private CityEdge findUpcomingActiveEdge(boolean preferUnjammed) {
        CityEdge fallback = null;
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            List<Integer> path = d.getFullNodePath();
            int startIdx = d.getPathCursor() + 1;
            for (int i = startIdx; i + 1 < path.size(); i++) {
                int u = path.get(i);
                int v = path.get(i + 1);
                if (findMidEdgeOccupant(u, v) != null) continue;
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
        int activeTotal = engine.getCumulativeProposedTime();
        boolean anyUnreachable = false;
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            int rem = d.getRoute().totalTravelTicks();
            if (rem == Integer.MAX_VALUE) {
                anyUnreachable = true;
            } else {
                activeTotal += d.getTotalSimulatedTicks() + rem;
            }
        }
        lastPlannedActiveEta = anyUnreachable ? Integer.MAX_VALUE : activeTotal;
    }

    private void refreshEvidence() {
        if (engine == null) return;
        int activeEta = (engine.getCumulativeProposedTime() > 0 && engine.getActiveDispatches().isEmpty())
                ? engine.getCumulativeProposedTime()
                : lastPlannedActiveEta;
        int staticRef = (engine.getCumulativeStaticTime() > 0 && engine.getActiveDispatches().isEmpty())
                ? engine.getCumulativeStaticTime()
                : initialStaticBaselineEta;

        if (activeEta == Integer.MAX_VALUE) {
            travelTimeCard.setValues("BOXED IN (No Path)", "Reopen a closed road to resume | Tick " + standaloneTick);
        } else {
            double savedPct = (staticRef > 0) ? (100.0 * (staticRef - activeEta) / staticRef) : 0.0;
            String deltaStr = (savedPct >= 0.0)
                    ? String.format("%.1f%% faster", savedPct)
                    : String.format("+%.1f%% detour", -savedPct);
            travelTimeCard.setValues(
                    String.format("%d vs %d ticks", activeEta, staticRef),
                    engine.getRoutingMode().name() + " | " + deltaStr + " | Tick " + standaloneTick
            );
        }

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

    public boolean hasMovableVehicles() {
        if (engine == null) return false;
        if (engine.getActiveDispatches().isEmpty()) return false;
        return !engine.areAllActiveVehiclesStalled();
    }

    public boolean hasActiveWork() {
        return hasMovableVehicles();
    }

    // ---- Global TopControlBar hooks ----

    public void stepFromTopBar() {
        if (playTimer.isRunning()) {
            playTimer.stop();
            playBtn.setText("Play / Pause City Sim");
        }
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
