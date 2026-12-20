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
    private final JLabel subLabel;

    public KpiCardPanel(String title) {
        this(title, "--");
    }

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
        subLabel = new JLabel(" ");
        subLabel.setFont(subLabel.getFont().deriveFont(Font.PLAIN, 11f));
        subLabel.setForeground(new Color(0x475569));
        add(titleLbl);
        add(valueLabel);
        add(subLabel);
    }

    public void setValue(String value) {
        valueLabel.setText(value);
    }

    public void setValues(String primary, String secondary) {
        valueLabel.setText(primary == null ? "--" : primary);
        subLabel.setText((secondary == null || secondary.isBlank()) ? " " : secondary);
    }
}
