package com.factorysim.ui.common;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.ui.ThemePalette;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;

public class ValidatorBadgePanel extends JPanel {
    private final JLabel status = new JLabel("VALIDATOR: NOT RUN");

    public ValidatorBadgePanel() {
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createLineBorder(ThemePalette.BORDER));
        add(status);
    }

    public void update(ValidationReport report) {
        if (report.isValid()) {
            status.setText(report.getModuleName() + ": PASS (0 violations)");
            status.setForeground(ThemePalette.M1_TEAL);
        } else {
            status.setText(report.getModuleName() + ": FAIL (" + report.getViolations().size() + ")");
            status.setForeground(ThemePalette.ROAD_JAM);
        }
    }

    public void updateReport(ValidationReport report) {
        update(report);
    }
}
