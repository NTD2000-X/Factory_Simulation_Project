package com.factorysim.ui.tab4;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/** [M1-5.1] Full end-to-end Parts 1 -> 2 -> 3 pipeline overview and benchmark launcher. */
public class PipelineDashboardTab extends JPanel {
    public PipelineDashboardTab() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));

        JPanel top = new JPanel();
        top.add(new JLabel("End-to-End Smart Factory Pipeline (Parts 1 -> 2 <-> 3)"));
        top.add(new JButton("Run Full Benchmark Suite (Background)"));
        add(top, BorderLayout.NORTH);
        add(new BenchmarkChartPanel(), BorderLayout.CENTER);
    }
}
