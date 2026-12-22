package com.factorysim.ui.tab2;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockCityStub;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.LifoCarLoader;
import com.factorysim.part2.OrderIntakeQueue;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.Part2Validator;
import com.factorysim.part2.PickTourSolver;
import com.factorysim.part2.SShapeBaseline;
import com.factorysim.part2.TripBuilder;
import com.factorysim.part3.CityGraph;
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
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * [M2-3.3 / M2-4.x] Complete 3-panel fulfillment, picking animation, rush insertion,
 * blocked-aisle replanning, Held-Karp oracle, and LIFO car loading workspace.
 */
public class FulfillmentTabPanel extends JPanel {
    private final PickerCanvas pickerCanvas = new PickerCanvas();
    private final LifoStackView lifoStackView = new LifoStackView();
    private final EventLogPanel eventLog = new EventLogPanel();

    private final KpiCardPanel walkDistCard = new KpiCardPanel("Picker Walk (A*+2-Opt vs S-Shape)", "--");
    private final KpiCardPanel heldKarpCard = new KpiCardPanel("2-Opt vs. Held-Karp Gap (k<=12)", "--");
    private final KpiCardPanel knapsackCard = new KpiCardPanel("Knapsack DP vs. Greedy Value", "--");
    private final KpiCardPanel lifoCard = new KpiCardPanel("LIFO Rehandles (Proposed vs ID)", "0 vs. --");
    private final KpiCardPanel replanCard = new KpiCardPanel("Replan Latency / Makespan", "--");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();
    private final JComboBox<String> pickerModeCombo = new JComboBox<>(new String[]{
            "Picker: Zone Batch + A* + 2-Opt",
            "Picker: Round-Robin + S-Shape"
    });
    private final JComboBox<String> tripModeCombo = new JComboBox<>(new String[]{
            "Trips: 0/1 Knapsack DP (Weight)",
            "Trips: 2D Dual-Cap DP (W + Vol)",
            "Trips: Greedy Baseline"
    });

    private final Part2Validator validator = new Part2Validator();
    private final StatsCounter stats = new StatsCounter();

    private FulfillmentEngineImpl engine;
    private CityGraph cityGraph;
    private WarehouseGrid warehouseGrid;
    private int standaloneTick = 0;
    private int rushSeq = 1;
    private Timer playTimer;

    public FulfillmentTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadSampleBtn = makeBtn("Load Standalone Sample");
        loadSampleBtn.addActionListener(e -> loadStandaloneDemo());

        // pickerModeCombo initialized as field
        pickerModeCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        pickerModeCombo.setMaximumSize(new Dimension(270, 28));
        pickerModeCombo.addActionListener(e -> {
            if (engine != null) {
                engine.setUseProposedPickerMode(pickerModeCombo.getSelectedIndex() == 0);
                eventLog.appendLine("Switched picker mode -> " + pickerModeCombo.getSelectedItem());
            }
        });

        // tripModeCombo initialized as field
        tripModeCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        tripModeCombo.setMaximumSize(new Dimension(270, 28));
        tripModeCombo.addActionListener(e -> {
            if (engine == null) return;
            int idx = tripModeCombo.getSelectedIndex();
            engine.setUseKnapsackDp(idx != 2);
            engine.setUseDualCapacity(idx == 1);
            eventLog.appendLine("Switched trip builder -> " + tripModeCombo.getSelectedItem());
        });

        JButton playPauseBtn = makeBtn("Play / Pause Animation");
        playPauseBtn.addActionListener(e -> togglePlayTimer());

        JButton step1Btn = makeBtn("Step +1 Tick");
        step1Btn.addActionListener(e -> advanceTicks(1));

        JButton step15Btn = makeBtn("Advance +15 Ticks");
        step15Btn.addActionListener(e -> advanceTicks(15));

        JButton buildTripsBtn = makeBtn("Build Trips & Load LIFO Stack");
        buildTripsBtn.addActionListener(e -> buildAndLoadStandaloneTrips());

        JButton rushBtn = makeBtn("Inject Rush Order (Cheapest Ins)");
        rushBtn.addActionListener(e -> injectStandaloneRushOrder());

        JButton blockModeBtn = makeBtn("Toggle Block Aisle Click Mode");
        blockModeBtn.addActionListener(e -> {
            boolean next = !pickerCanvas.isBlockAisleMode();
            pickerCanvas.setBlockAisleMode(next);
            eventLog.appendLine("Block Aisle Click Mode: " + (next ? "ON (click any white aisle)" : "OFF"));
        });

        JButton heldKarpBtn = makeBtn("Run Held-Karp Oracle (k<=12)");
        heldKarpBtn.addActionListener(e -> runHeldKarpComparison());

        JButton resetViewBtn = makeBtn("Reset Grid Zoom / Pan");
        resetViewBtn.addActionListener(e -> pickerCanvas.resetView());

        controls.add(loadSampleBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Algorithm Selectors:"));
        controls.add(pickerModeCombo);
        controls.add(Box.createVerticalStrut(4));
        controls.add(tripModeCombo);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Playback & Loading:"));
        controls.add(playPauseBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(step1Btn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(step15Btn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(buildTripsBtn);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Disruptions & Oracles (Wk 4):"));
        controls.add(rushBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(blockModeBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(heldKarpBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(resetViewBtn);

        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.SOUTH);

        pickerCanvas.setAisleClickListener(this::handleAisleBlockedClick);

        JPanel centerWrap = new JPanel(new BorderLayout(0, 8));
        centerWrap.add(pickerCanvas, BorderLayout.CENTER);
        centerWrap.add(lifoStackView, BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(walkDistCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(heldKarpCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(knapsackCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(lifoCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(replanCard);
        rightDock.add(Box.createVerticalStrut(6));
        rightDock.add(validatorBadge);

        add(leftDock, BorderLayout.WEST);
        add(centerWrap, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);

        playTimer = new Timer(120, e -> advanceTicks(1));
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
        rushSeq = 1;

        warehouseGrid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        cityGraph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        MockInboundStub inboundStub = new MockInboundStub(warehouseGrid);
        engine = new FulfillmentEngineImpl(inboundStub, 2);
        engine.setCityGraph(cityGraph);
        pickerCanvas.setEngine(engine);

        List<Order> orders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        for (int i = 0; i < Math.min(8, orders.size()); i++) {
            engine.submitOrder(orders.get(i), orders.get(i).getArrivalTick());
        }

        List<OrderIntakeQueue.ReservationOutcome> outcomes = engine.processPendingIntake();
        engine.assignAndPlanReservedPicks(stats);

        updateWalkComparisonCard();
        runHeldKarpComparison();
        refreshEvidence();

        eventLog.appendLine("--- Standalone Part 2 Loaded (" + outcomes.size() + " orders) ---");
        eventLog.appendLine(String.format("Reserved=%d | Backordered=%d | Click Play or Step +1",
                engine.getIntakeQueue().reservedCount(), engine.getIntakeQueue().backorderCount()));
        pickerCanvas.repaint();
    }

    private void togglePlayTimer() {
        if (engine == null) {
            loadStandaloneDemo();
        }
        if (playTimer.isRunning()) {
            playTimer.stop();
            eventLog.appendLine("t=" + standaloneTick + " | Playback PAUSED");
        } else {
            playTimer.start();
            eventLog.appendLine("t=" + standaloneTick + " | Playback STARTED");
        }
    }

    private void advanceTicks(int count) {
        if (engine == null) {
            loadStandaloneDemo();
            return;
        }
        for (int i = 0; i < count; i++) {
            standaloneTick++;
            List<Order> readyNow = engine.stepPickers(standaloneTick, stats);
            for (Order o : readyNow) {
                eventLog.appendLine(String.format("t=%03d | Order %s READY at dock!", standaloneTick, o.getOrderId()));
            }
            if (!engine.hasActiveWork() && playTimer.isRunning()) {
                playTimer.stop();
                eventLog.appendLine(String.format("t=%03d | All pickers finished at dock!", standaloneTick));
                buildAndLoadStandaloneTrips();
                break;
            }
        }
        refreshEvidence();
        pickerCanvas.repaint();
    }

    private void handleAisleBlockedClick(GridPos cell) {
        if (engine == null || warehouseGrid == null) return;
        if (warehouseGrid.isWall(cell) || cell.equals(warehouseGrid.getDockPos())) return;
        if (warehouseGrid.isBlocked(cell)) {
            engine.unblockAisle(cell, standaloneTick, stats);
            eventLog.appendLine(String.format("t=%03d | UNBLOCKED aisle (%d,%d) | replan=%.2f ms",
                    standaloneTick, cell.row(), cell.col(), engine.getLastReplanLatencyMs()));
        } else {
            engine.onAisleBlocked(cell, standaloneTick, stats);
            eventLog.appendLine(String.format("t=%03d | BLOCKED aisle (%d,%d) | replan=%.2f ms",
                    standaloneTick, cell.row(), cell.col(), engine.getLastReplanLatencyMs()));
            if (engine.hasActiveWork() && !engine.hasMovableActiveWork()) {
                eventLog.appendLine("WARNING: Pickers boxed in — click a red-X tile to unblock!");
            }
        }
        refreshEvidence();
        pickerCanvas.repaint();
    }

    private void injectStandaloneRushOrder() {
        if (engine == null) {
            loadStandaloneDemo();
        }
        Order rush = new Order(
                "RUSH-LIVE-" + (rushSeq++),
                standaloneTick,
                standaloneTick + 45,
                33,
                98.0,
                4,
                3,
                List.of(new OrderLine("SKU-A02", 1))
        );
        Order.OrderState st = engine.submitRushOrder(rush, standaloneTick, stats);
        eventLog.appendLine(String.format("t=%03d | RUSH %s -> %s (replan=%.2f ms)",
                standaloneTick, rush.getOrderId(), st, engine.getLastReplanLatencyMs()));
        refreshEvidence();
        pickerCanvas.repaint();
    }

    private void buildAndLoadStandaloneTrips() {
        if (engine == null) return;
        List<Order> pool = !engine.getReadyOrders().isEmpty()
                ? new ArrayList<>(engine.getReadyOrders())
                : new ArrayList<>(engine.getTrackedOrdersById().values());

        if (pool.isEmpty()) {
            eventLog.appendLine("No orders available to build trips.");
            return;
        }

        List<Vehicle> dpFleet = List.of(new Vehicle("VAN-1", 22, 16, 0), new Vehicle("VAN-2", 22, 16, 0));
        List<Vehicle> greedyFleet = List.of(new Vehicle("VAN-1", 22, 16, 0), new Vehicle("VAN-2", 22, 16, 0));
        TripBuilder tb = engine.getTripBuilder();

        TripBuilder.TripBuildResult dpRes = engine.isUseDualCapacity()
                ? tb.buildFleetTripsDualCapacity(pool, dpFleet, cityGraph, true, standaloneTick, stats)
                : tb.buildFleetTrips(pool, dpFleet, cityGraph, true, standaloneTick, stats);
        TripBuilder.TripBuildResult grRes = engine.isUseDualCapacity()
                ? tb.buildFleetTripsDualCapacity(pool, greedyFleet, cityGraph, false, standaloneTick, new StatsCounter())
                : tb.buildFleetTrips(pool, greedyFleet, cityGraph, false, standaloneTick, new StatsCounter());

        knapsackCard.setValue(String.format("DP %.0f vs Greedy %.0f", dpRes.totalPriorityValue(), grRes.totalPriorityValue()));

        if (!dpRes.trips().isEmpty()) {
            Trip firstTrip = dpRes.trips().get(0);
            // Reverse/shuffle stop order via MockCityStub to demonstrate LIFO vs Order-ID rehandle gap clearly
            List<Order> routeOrder = new ArrayList<>(firstTrip.assignedOrders());
            Collections.reverse(routeOrder);
            Route mockRoute = new MockCityStub().planTrip(
                    new Trip(firstTrip.tripId(), firstTrip.vehicle(), routeOrder, standaloneTick, firstTrip.totalValue(), firstTrip.totalWeight()),
                    standaloneTick,
                    stats
            );
            engine.loadCarLifo(firstTrip, mockRoute, stats);
            LifoCarLoader.LoadingComparison cmp = engine.getLastLifoComparison();
            if (cmp != null) {
                lifoCard.setValue(cmp.proposedRehandles() + " vs. " + cmp.baselineRehandles() + " rehandles");
                lifoStackView.updateComparison(firstTrip.tripId() + " (" + firstTrip.vehicle().getCarId() + ")", cmp);
            }
            eventLog.appendLine(String.format("t=%03d | Loaded %d trips (DP=%.0f vs Greedy=%.0f, deferred=%d)",
                    standaloneTick, dpRes.trips().size(), dpRes.totalPriorityValue(), grRes.totalPriorityValue(), dpRes.deferredOrders().size()));
        }
        refreshEvidence();
    }

    private void runHeldKarpComparison() {
        if (engine == null || warehouseGrid == null) return;
        for (Picker p : engine.getPickers()) {
            PickTourSolver.TourPlan plan = engine.getActiveTours().get(p.getPickerId());
            if (plan == null || plan.orderedStops().isEmpty() || plan.orderedStops().size() > 12) continue;

            List<GridPos> pts = new ArrayList<>();
            pts.add(warehouseGrid.getDockPos());
            for (StockAllocation s : plan.orderedStops()) pts.add(s.accessTile());
            int[][] dm = engine.getPathfinder().computeDistanceMatrix(warehouseGrid, pts, new StatsCounter());

            StatsCounter hkStats = new StatsCounter();
            PickTourSolver.HeldKarpResult hk = engine.getTourSolver().solveHeldKarpWithTour(dm, hkStats);
            double gap = engine.getTourSolver().computeOptimalityGapPercent(plan.twoOptSteps(), hk.optimalDistance());
            heldKarpCard.setValue(String.format("2-Opt=%d vs HK=%d (+%.1f%%)", plan.twoOptSteps(), hk.optimalDistance(), gap));
            eventLog.appendLine(String.format("Held-Karp (%s, k=%d): exact=%d, 2-Opt=%d (gap=%.2f%%, states=%d)",
                    p.getPickerId(), plan.orderedStops().size(), hk.optimalDistance(), plan.twoOptSteps(), gap, hk.dpStatesEvaluated()));
            return;
        }
    }

    private void updateWalkComparisonCard() {
        if (engine == null || warehouseGrid == null) return;
        int proposedWalk = 0;
        int sShapeWalk = 0;
        for (Picker p : engine.getPickers()) {
            PickTourSolver.TourPlan plan = engine.getActiveTours().get(p.getPickerId());
            if (plan != null) {
                proposedWalk += plan.twoOptSteps();
                List<GridPos> tiles = new ArrayList<>();
                for (StockAllocation s : plan.orderedStops()) tiles.add(s.accessTile());
                SShapeBaseline.SShapeResult base = engine.getSShapeBaseline()
                        .evaluateSShapeTour(warehouseGrid, warehouseGrid.getDockPos(), tiles, engine.getPathfinder(), new StatsCounter());
                sShapeWalk += base.totalWalkSteps();
            }
        }
        double pctSaved = (sShapeWalk > 0) ? (100.0 * (sShapeWalk - proposedWalk) / sShapeWalk) : 0.0;
        walkDistCard.setValue(String.format("%d vs %d (-%.1f%%)", proposedWalk, sShapeWalk, pctSaved));
    }

    private void refreshEvidence() {
        if (engine == null) return;
        replanCard.setValue(String.format("%.2f ms | T=%d | Steps=%d",
                engine.getLastReplanLatencyMs(), standaloneTick, engine.getTotalPickerWalkSteps()));
        ValidationReport report = validator.verifyEngineState(engine);
        validatorBadge.update(report);
    }

    public void stepFromTopBar() {
        advanceTicks(1);
    }

    public void resetFromTopBar() {
        loadStandaloneDemo();
    }

    public void setAlgorithmModeFromTopBar(boolean proposed) {
        pickerModeCombo.setSelectedIndex(proposed ? 0 : 1);
        tripModeCombo.setSelectedIndex(proposed ? 1 : 2);
    }

    public int getStandaloneTick() { return standaloneTick; }

    public boolean hasActiveWork() { return engine != null && engine.hasMovableActiveWork(); }

    public String getLastValidatorStatus() {
        if (engine == null) return "VALIDATOR: READY";
        ValidationReport r = validator.verifyEngineState(engine);
        return r.isValid() ? "VALIDATOR: PASS (0)" : "VALIDATOR: FAIL (" + r.getViolations().size() + ")";
    }
}
