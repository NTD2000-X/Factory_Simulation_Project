package com.factorysim.ui.tab4;

import com.factorysim.ui.ThemePalette;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;

/** [M1-5.1] Displays live SwingWorker benchmark progress and exported CSV summary tables. */
public class BenchmarkChartPanel extends JPanel {
    public BenchmarkChartPanel() {
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createLineBorder(ThemePalette.BORDER));
        add(new JLabel("TODO [M1-5.1]: Run seeded scaling benchmarks in SwingWorker and display summary metrics"));
    }
}
