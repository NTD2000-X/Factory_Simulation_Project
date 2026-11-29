package com.factorysim.ui.tab3;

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
    public CityTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(new JButton("Load Standalone Sample"));
        controls.add(new JCheckBox("Show Explored A* Frontier", false));
        controls.add(new JButton("Add Traffic Jam Mode"));
        controls.add(new JButton("Close / Reopen Road Mode"));
        controls.add(new JButton("Shift Tram Timetable"));
        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(new EventLogPanel(), BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(new KpiCardPanel("Fleet Travel Time (TD vs Static)", "--"));
        rightDock.add(new KpiCardPanel("Nodes Expanded (TD-A* vs Dijk)", "--"));
        rightDock.add(new KpiCardPanel("p95 Query / Replan Latency", "-- ms"));
        rightDock.add(new ValidatorBadgePanel());

        add(leftDock, BorderLayout.WEST);
        add(new CityMapCanvas(), BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }
}
