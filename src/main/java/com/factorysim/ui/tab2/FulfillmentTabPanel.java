package com.factorysim.ui.tab2;

import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** [M2-3.3] 3-panel fulfillment & LIFO car loading workspace. */
public class FulfillmentTabPanel extends JPanel {
    public FulfillmentTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));
        controls.add(new JButton("Load Standalone Sample"));
        controls.add(new JButton("Inject Rush Order"));
        controls.add(new JButton("Toggle Block Aisle Mode"));
        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(new EventLogPanel(), BorderLayout.SOUTH);

        JPanel centerWrap = new JPanel(new BorderLayout(0, 8));
        centerWrap.add(new PickerCanvas(), BorderLayout.CENTER);
        centerWrap.add(new LifoStackView(), BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(new KpiCardPanel("Total Picker Walk Distance", "--"));
        rightDock.add(new KpiCardPanel("Knapsack vs. Greedy Value", "--"));
        rightDock.add(new KpiCardPanel("LIFO Unloading Rehandles", "0 vs. --"));
        rightDock.add(new ValidatorBadgePanel());

        add(leftDock, BorderLayout.WEST);
        add(centerWrap, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }
}
