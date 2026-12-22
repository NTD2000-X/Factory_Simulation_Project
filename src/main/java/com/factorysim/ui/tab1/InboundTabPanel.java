package com.factorysim.ui.tab1;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.io.SeededGenerator;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.Crate;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part1.CargoSorter;
import com.factorysim.part1.InboundEngineImpl;
import com.factorysim.part1.Part1Validator;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.Timer;
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * [M1-3.2] Tab 1 animated analytical workspace: Inbound Cargo, Sorting & Shelf Slotting.
 * Animates sorted crates moving one-by-one from the Receiving Dock into their assigned shelves,
 * with synced Packing/Sorting dropdowns and live Part1Validator verification.
 */
public class InboundTabPanel extends JPanel {
    private record QueuedCrate(String batchId, String truckId, int arrivalTick, Crate crate) {}

    private final WarehouseHeatmapCanvas canvas = new WarehouseHeatmapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();
    private final KpiCardPanel kpiDist = new KpiCardPanel("Weighted Pick Distance");
    private final KpiCardPanel kpiOps = new KpiCardPanel("Ops / Shelves Scanned");
    private final KpiCardPanel kpiReject = new KpiCardPanel("Rejected Crates");
    private final ValidatorBadgePanel validatorPanel = new ValidatorBadgePanel();

    private final JComboBox<InboundEngineImpl.PackingMode> algoCombo =
            new JComboBox<>(InboundEngineImpl.PackingMode.values());
    private final JComboBox<InboundEngineImpl.SortMode> sortCombo =
            new JComboBox<>(InboundEngineImpl.SortMode.values());
    private final JButton playPauseBtn = new JButton("Play / Pause Slotting");

    private final CargoSorter sorter = new CargoSorter();
    private final Deque<QueuedCrate> pendingQueue = new ArrayDeque<>();
    private final Map<String, ShelfSlot> slotById = new HashMap<>();
    private final StatsCounter cumulativeStats = new StatsCounter();

    private InboundEngineImpl engine;
    private Timer animTimer;
    private long activeSeed = 42L;
    private double cumulativeWeightedDist = 0.0;
    private int totalIn = 0;
    private int totalPlaced = 0;
    private int totalRejected = 0;
    private int rushCounter = 1;
    private ValidationReport lastReport;

    public InboundTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        // Left Dock (280px)
        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadBtn = makeBtn("Load Standalone Sample");
        JButton stepCrateBtn = makeBtn("Step +1 Crate");
        JButton finishAllBtn = makeBtn("Unload Queue Instantly");
        JButton rushBtn = makeBtn("Spawn Rush Truck (+15)");
        JCheckBox popToggle = new JCheckBox("Popularity Heatmap");
        JCheckBox blockToggle = new JCheckBox("Block Aisle Click Mode");
        popToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
        blockToggle.setAlignmentX(Component.LEFT_ALIGNMENT);
        playPauseBtn.setAlignmentX(Component.LEFT_ALIGNMENT);

        algoCombo.setSelectedItem(InboundEngineImpl.PackingMode.BEST_FIT_TREEMAP);
        algoCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        algoCombo.setMaximumSize(new Dimension(270, 28));

        sortCombo.setSelectedItem(InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);
        sortCombo.setAlignmentX(Component.LEFT_ALIGNMENT);
        sortCombo.setMaximumSize(new Dimension(270, 28));

        controls.add(loadBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Packing Algorithm:"));
        controls.add(algoCombo);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Sorting Algorithm:"));
        controls.add(sortCombo);
        controls.add(Box.createVerticalStrut(8));
        controls.add(new JLabel("Live Unloading Playback:"));
        controls.add(playPauseBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(stepCrateBtn);
        controls.add(Box.createVerticalStrut(4));
        controls.add(finishAllBtn);
        controls.add(Box.createVerticalStrut(8));
        controls.add(rushBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(popToggle);
        controls.add(blockToggle);

        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.CENTER);

        // Right Dock (340px)
        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(kpiDist);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(kpiOps);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(kpiReject);
        rightDock.add(Box.createVerticalStrut(8));
        rightDock.add(validatorPanel);

        add(leftDock, BorderLayout.WEST);
        add(new JScrollPane(canvas), BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);

        animTimer = new Timer(160, e -> stepOneCrate());

        // Wire listeners
        loadBtn.addActionListener(e -> loadStandaloneDemo(true));
        playPauseBtn.addActionListener(e -> toggleLocalPlay());
        stepCrateBtn.addActionListener(e -> {
            if (animTimer.isRunning()) stopLocalPlay();
            stepOneCrate();
        });
        finishAllBtn.addActionListener(e -> unloadAllPendingNow());
        rushBtn.addActionListener(e -> spawnRushTruck());
        popToggle.addActionListener(e -> canvas.setPopularityMode(popToggle.isSelected()));
        blockToggle.addActionListener(e -> canvas.setBlockAisleMode(blockToggle.isSelected()));

        // Sync dropdown changes immediately with engine & KPI cards
        algoCombo.addActionListener(e -> {
            if (engine != null) {
                engine.setPackingMode((InboundEngineImpl.PackingMode) algoCombo.getSelectedItem());
                eventLog.append("Packing mode -> " + engine.getPackingMode());
                refreshKpis();
            }
        });
        sortCombo.addActionListener(e -> {
            if (engine != null) {
                engine.setSortMode((InboundEngineImpl.SortMode) sortCombo.getSelectedItem());
                eventLog.append("Sorting mode -> " + engine.getSortMode());
                refreshKpis();
            }
        });

        canvas.setOnAisleClicked(pos -> {
            if (engine != null) {
                if (engine.getWarehouseGrid().isBlocked(pos)) {
                    engine.unblockAisle(pos);
                    eventLog.append("Aisle UNBLOCKED at (" + pos.row() + "," + pos.col() + ") -> BFS recomputed");
                } else {
                    engine.onAisleBlocked(pos);
                    eventLog.append("Aisle blocked at (" + pos.row() + "," + pos.col() + ") -> BFS recomputed");
                }
                canvas.clearAnimation(pendingQueue.size(), "BFS dock distances recomputed");
                refreshValidator();
            }
        });
    }

    private JButton makeBtn(String text) {
        JButton b = new JButton(text);
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        return b;
    }

    public void setSeed(long seed) {
        this.activeSeed = seed;
    }

    public void setAnimationDelayMs(int delayMs) {
        animTimer.setDelay(Math.max(25, delayMs));
    }

    public void setAlgorithmModeFromTopBar(boolean proposed) {
        if (proposed) {
            algoCombo.setSelectedItem(InboundEngineImpl.PackingMode.BEST_FIT_TREEMAP);
            sortCombo.setSelectedItem(InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);
        } else {
            algoCombo.setSelectedItem(InboundEngineImpl.PackingMode.FIRST_FIT);
            sortCombo.setSelectedItem(InboundEngineImpl.SortMode.ARRIVAL_ORDER);
        }
    }

    public void stepFromTopBar() {
        if (engine == null) {
            loadStandaloneDemo(false);
        }
        stepOneCrate();
    }

    public boolean hasPendingCrates() {
        return !pendingQueue.isEmpty();
    }

    public void resetFromTopBar() {
        stopLocalPlay();
        loadStandaloneDemo(false);
    }

    public ValidationReport getLastValidationReport() {
        return lastReport;
    }

    private void loadStandaloneDemo(boolean autoPlay) {
        stopLocalPlay();
        pendingQueue.clear();
        cumulativeStats.reset();
        cumulativeWeightedDist = 0.0;
        totalIn = 0;
        totalPlaced = 0;
        totalRejected = 0;
        rushCounter = 1;

        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        List<CargoBatch> batches = ScenarioLoader.loadCargoBatches("/scenarios/demo_small/catalog_and_cargo.csv");

        engine = new InboundEngineImpl(grid);
        engine.setPackingMode((InboundEngineImpl.PackingMode) algoCombo.getSelectedItem());
        engine.setSortMode((InboundEngineImpl.SortMode) sortCombo.getSelectedItem());

        slotById.clear();
        for (ShelfSlot s : grid.getShelves()) {
            slotById.put(s.getSlotId(), s);
        }

        for (CargoBatch b : batches) {
            enqueueSortedBatch(b);
        }

        canvas.setGrid(grid);
        canvas.clearAnimation(pendingQueue.size(), "Loaded demo_small (" + pendingQueue.size() + " sorted crates queued)");
        eventLog.append("--- Loaded demo_small (" + pendingQueue.size() + " crates, " + engine.getPackingMode() + ") ---");
        refreshKpis();
        refreshValidator();

        if (autoPlay) {
            startLocalPlay();
        }
    }

    private void enqueueSortedBatch(CargoBatch batch) {
        InboundEngineImpl.SortMode mode = (InboundEngineImpl.SortMode) sortCombo.getSelectedItem();
        List<Crate> ordered = switch (mode) {
            case ARRIVAL_ORDER -> new ArrayList<>(batch.crates());
            case MERGE_SORT -> sorter.mergeSort(batch.crates(), cumulativeStats);
            case COUNTING_RADIX_SORT -> sorter.countingRadixSort(batch.crates(), cumulativeStats);
        };
        for (Crate c : ordered) {
            pendingQueue.offer(new QueuedCrate(batch.batchId(), batch.truckId(), batch.arrivalTick(), c));
        }
    }

    private void stepOneCrate() {
        if (engine == null) {
            loadStandaloneDemo(false);
        }
        QueuedCrate next = pendingQueue.poll();
        if (next == null) {
            stopLocalPlay();
            canvas.clearAnimation(0, "All queued crates processed (" + totalPlaced + " placed, " + totalRejected + " rejected)");
            return;
        }

        // Preserve user's selected sortMode while passing the pre-sorted single crate through InboundEngine
        InboundEngineImpl.SortMode savedSort = engine.getSortMode();
        engine.setSortMode(InboundEngineImpl.SortMode.ARRIVAL_ORDER);
        var rep = engine.receive(
                new CargoBatch(next.batchId(), next.truckId(), next.arrivalTick(), List.of(next.crate())),
                next.arrivalTick(),
                cumulativeStats
        );
        engine.setSortMode(savedSort);

        totalIn++;
        totalPlaced += rep.placedCount();
        totalRejected += rep.rejectedCount();
        cumulativeWeightedDist += rep.weightedPickDistance();

        Crate c = next.crate();
        if (rep.placedCount() > 0) {
            ShelfSlot placedSlot = findSlotHoldingCrate(c);
            String slotLabel = (placedSlot != null) ? placedSlot.getSlotId() : "?";
            String banner = String.format("Slotted %s (Pop %d, Z%d, sz=%d) -> %s",
                    c.crateId(), c.popularityClass(), c.zoneId(), c.size(), slotLabel);
            canvas.animateSlotPlacement(placedSlot, banner, pendingQueue.size());
            eventLog.append(String.format("[%s] %s -> %s (Pop=%d, dist=%d)",
                    next.batchId(), c.crateId(), slotLabel, c.popularityClass(),
                    placedSlot != null ? placedSlot.getDistanceToDock() : -1));
        } else {
            String banner = String.format("REJECTED %s (Zone %d full / sz=%d)", c.crateId(), c.zoneId(), c.size());
            canvas.animateSlotPlacement(null, banner, pendingQueue.size());
            eventLog.append("[" + next.batchId() + "] REJECTED " + c.crateId() + " (Zone " + c.zoneId() + " full)");
        }

        refreshKpis();
        refreshValidator();

        if (pendingQueue.isEmpty() && animTimer.isRunning()) {
            stopLocalPlay();
            eventLog.append("Queue finished: placed=" + totalPlaced + ", rejected=" + totalRejected);
        }
    }

    private void unloadAllPendingNow() {
        stopLocalPlay();
        if (engine == null) {
            loadStandaloneDemo(false);
        }
        while (!pendingQueue.isEmpty()) {
            stepOneCrate();
        }
    }

    private void spawnRushTruck() {
        spawnRushTruck(true);
    }

    private void spawnRushTruck(boolean autoPlay) {
        if (engine == null) {
            loadStandaloneDemo(false);
        }
        String batchId = "RUSH-" + rushCounter;
        SeededGenerator gen = new SeededGenerator(activeSeed * 31L + 1000L + rushCounter);
        CargoBatch batch = gen.generateCargoBatch(batchId, "TRK-R" + rushCounter, rushCounter * 10, 15, 6);
        rushCounter++;

        enqueueSortedBatch(batch);
        eventLog.append("Arrived " + batchId + " (+15 sorted crates -> queue=" + pendingQueue.size() + ")");
        canvas.clearAnimation(pendingQueue.size(), "Rush Truck " + batchId + " arrived at Dock (+15 crates)");
        refreshKpis();

        if (autoPlay && !animTimer.isRunning()) {
            startLocalPlay();
        }
    }

    private ShelfSlot findSlotHoldingCrate(Crate crate) {
        for (StockAllocation alloc : engine.getInventoryIndex().lookup(crate.sku())) {
            if (alloc.crateId().equals(crate.crateId())) {
                return slotById.get(alloc.slotId());
            }
        }
        return null;
    }

    private void toggleLocalPlay() {
        if (engine == null) {
            loadStandaloneDemo(true);
            return;
        }
        if (animTimer.isRunning()) {
            stopLocalPlay();
        } else {
            if (pendingQueue.isEmpty()) {
                spawnRushTruck(false);
            }
            startLocalPlay();
        }
    }

    private void startLocalPlay() {
        animTimer.start();
        playPauseBtn.setText("Pause Slotting");
    }

    private void stopLocalPlay() {
        if (animTimer.isRunning()) {
            animTimer.stop();
        }
        playPauseBtn.setText("Play / Pause Slotting");
    }

    private void refreshKpis() {
        if (engine == null) return;
        long ops = cumulativeStats.treeQueries + cumulativeStats.shelvesScanned + cumulativeStats.heapPops;
        kpiDist.setValues(String.format("%.1f", cumulativeWeightedDist),
                "Active: " + engine.getPackingMode().name() + " | " + engine.getSortMode().name());
        kpiOps.setValues(String.valueOf(ops),
                "Sort comps: " + cumulativeStats.comparisons + " | Queue: " + pendingQueue.size());
        kpiReject.setValues(String.valueOf(totalRejected),
                "Placed: " + totalPlaced + " / In: " + totalIn);
    }

    private void refreshValidator() {
        if (engine == null) return;
        lastReport = new Part1Validator().verify(
                engine.getWarehouseGrid(), engine.getInventoryIndex(), totalIn, totalRejected);
        validatorPanel.updateReport(lastReport);
    }
}
