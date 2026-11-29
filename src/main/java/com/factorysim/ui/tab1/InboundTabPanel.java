package com.factorysim.ui.tab1;

import com.factorysim.ui.ThemePalette;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** [M1-3.2] 3-panel workspace: Left Dock (280px) | Center Canvas | Right Evidence (340px). */
public class InboundTabPanel extends JPanel {
    public InboundTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(new JButton("Load Standalone Sample"));
        controls.add(new JButton("Spawn Rush Truck (+15 Crates)"));
        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(new EventLogPanel(), BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(new KpiCardPanel("Weighted Pick Distance", "--"));
        rightDock.add(new KpiCardPanel("Shelf Utilization %", "--"));
        rightDock.add(new KpiCardPanel("Shelves Scanned / Crate", "--"));
        rightDock.add(new ValidatorBadgePanel());

        add(leftDock, BorderLayout.WEST);
        add(new WarehouseHeatmapCanvas(), BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }
}
