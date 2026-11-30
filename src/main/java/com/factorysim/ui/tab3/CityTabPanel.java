package com.factorysim.ui.tab3;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.part3.CityGraph;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** [M3-3.3] 3-panel mini-city routing, traffic jam, and tram avoidance workspace. */
public class CityTabPanel extends JPanel {
    private final CityMapCanvas mapCanvas = new CityMapCanvas();
    private final EventLogPanel eventLog = new EventLogPanel();

    public CityTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadSampleBtn = new JButton("Load Standalone Sample");
        loadSampleBtn.addActionListener(e -> {
            CityGraph loaded = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
            mapCanvas.setGraph(loaded);
            eventLog.appendLine("Loaded demo_small city graph (" + loaded.getNodes().size() + " nodes)");
        });

        controls.add(loadSampleBtn);
        controls.add(new JCheckBox("Show Explored A* Frontier", false));
        controls.add(new JButton("Add Traffic Jam Mode"));
        controls.add(new JButton("Close / Reopen Road Mode"));
        controls.add(new JButton("Shift Tram Timetable"));
        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(new KpiCardPanel("Fleet Travel Time (TD vs Static)", "--"));
        rightDock.add(new KpiCardPanel("Nodes Expanded (TD-A* vs Dijk)", "--"));
        rightDock.add(new KpiCardPanel("p95 Query / Replan Latency", "-- ms"));
        rightDock.add(new ValidatorBadgePanel());

        add(leftDock, BorderLayout.WEST);
        add(mapCanvas, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }
}