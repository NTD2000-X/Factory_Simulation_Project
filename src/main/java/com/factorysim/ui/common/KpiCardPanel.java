package com.factorysim.ui.common;

import com.factorysim.ui.ThemePalette;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Font;

public class KpiCardPanel extends JPanel {
    private final JLabel valueLabel;

    public KpiCardPanel(String title, String initialValue) {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(Color.WHITE);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(ThemePalette.BORDER),
                BorderFactory.createEmptyBorder(8, 10, 8, 10)
        ));
        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(titleLbl.getFont().deriveFont(Font.BOLD, 11f));
        valueLabel = new JLabel(initialValue);
        valueLabel.setFont(valueLabel.getFont().deriveFont(Font.BOLD, 16f));
        add(titleLbl);
        add(valueLabel);
    }

    public void setValue(String value) {
        valueLabel.setText(value);
    }
}
