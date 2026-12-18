package com.factorysim.ui.tab1;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.io.SeededGenerator;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.CargoBatch;
import com.factorysim.core.model.WarehouseGrid;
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
import javax.swing.border.EmptyBorder;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;

/**
 * [M1-3.2] Tab 1 standalone analytical workspace: Inbound Cargo, Sorting & Shelf Slotting.
 */
public class InboundTabPanel extends JPanel {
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

    private InboundEngineImpl engine;
    private int totalIn = 0;
    private int totalRejected = 0;
    private int rushCounter = 1;

    public InboundTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(new EmptyBorder(8, 8, 8, 8));

        // Left Dock (280px)
        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));

        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadBtn = new JButton("Load Standalone Sample");
        JButton rushBtn = new JButton("Spawn Rush Truck (+15)");
        JCheckBox popToggle = new JCheckBox("Popularity Heatmap");
        JCheckBox blockToggle = new JCheckBox("Block Aisle Click Mode");

        algoCombo.setSelectedItem(InboundEngineImpl.PackingMode.BEST_FIT_TREEMAP);
        sortCombo.setSelectedItem(InboundEngineImpl.SortMode.COUNTING_RADIX_SORT);

        controls.add(loadBtn);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Packing Algorithm:"));
        controls.add(algoCombo);
        controls.add(Box.createVerticalStrut(6));
        controls.add(new JLabel("Sorting Algorithm:"));
        controls.add(sortCombo);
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

        // Wire listeners
        loadBtn.addActionListener(e -> loadStandaloneDemo());
        rushBtn.addActionListener(e -> spawnRushTruck());
        popToggle.addActionListener(e -> canvas.setPopularityMode(popToggle.isSelected()));
        blockToggle.addActionListener(e -> canvas.setBlockAisleMode(blockToggle.isSelected()));
        canvas.setOnAisleClicked(pos -> {
            if (engine != null) {
                engine.onAisleBlocked(pos);
                eventLog.append("Aisle blocked at (" + pos.row() + "," + pos.col() + ") -> BFS recomputed");
                refreshValidator();
            }
        });
    }

    private void loadStandaloneDemo() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        List<CargoBatch> batches = ScenarioLoader.loadCargoBatches("/scenarios/demo_small/catalog_and_cargo.csv");

        engine = new InboundEngineImpl(grid);
        engine.setPackingMode((InboundEngineImpl.PackingMode) algoCombo.getSelectedItem());
        engine.setSortMode((InboundEngineImpl.SortMode) sortCombo.getSelectedItem());

        StatsCounter stats = new StatsCounter();
        double weightedDist = 0.0;
        totalIn = 0;
        totalRejected = 0;

        for (CargoBatch b : batches) {
            totalIn += b.crates().size();
            var rep = engine.receive(b, b.arrivalTick(), stats);
            weightedDist += rep.weightedPickDistance();
            totalRejected += rep.rejectedCount();
            eventLog.append("Batch " + b.batchId() + ": placed=" + rep.placedCount() + ", rej=" + rep.rejectedCount());
        }

        canvas.setGrid(grid);
        long ops = stats.treeQueries + stats.shelvesScanned + stats.heapPops;
        kpiDist.setValues(String.format("%.1f", weightedDist), "Active: " + engine.getPackingMode().name());
        kpiOps.setValues(String.valueOf(ops), "Sort comps: " + stats.comparisons);
        kpiReject.setValues(String.valueOf(totalRejected), "Total crates in: " + totalIn);
        refreshValidator();
    }

    private void spawnRushTruck() {
        if (engine == null) {
            loadStandaloneDemo();
            return;
        }
        SeededGenerator gen = new SeededGenerator(1000L + rushCounter);
        CargoBatch batch = gen.generateCargoBatch("RUSH-" + rushCounter, "TRK-R" + rushCounter, rushCounter * 10, 15, 6);
        rushCounter++;

        StatsCounter stats = new StatsCounter();
        totalIn += batch.crates().size();
        var rep = engine.receive(batch, batch.arrivalTick(), stats);
        totalRejected += rep.rejectedCount();
        eventLog.append("Rush " + batch.batchId() + ": placed=" + rep.placedCount() + ", rej=" + rep.rejectedCount());
        kpiReject.setValues(String.valueOf(totalRejected), "Total crates in: " + totalIn);
        canvas.repaint();
        refreshValidator();
    }

    private void refreshValidator() {
        if (engine == null) return;
        ValidationReport report = new Part1Validator().verify(
                engine.getWarehouseGrid(), engine.getInventoryIndex(), totalIn, totalRejected);
        validatorPanel.updateReport(report);
    }
}
