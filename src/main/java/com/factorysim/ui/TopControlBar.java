package com.factorysim.ui;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JRadioButton;
import javax.swing.JSlider;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import java.awt.Dimension;
import java.awt.FlowLayout;

/** Fixed 52px top simulation header bar. Owned by Member 1. */
public class TopControlBar extends JPanel {
    private final JLabel tickLabel = new JLabel("TICK: 0000");
    private final JLabel validatorBadge = new JLabel("VALIDATOR: READY");

    public TopControlBar() {
        setPreferredSize(new Dimension(1440, 52));
        setLayout(new FlowLayout(FlowLayout.LEFT, 10, 10));
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.BORDER));

        add(new JLabel("Scenario:"));
        add(new JComboBox<>(new String[]{"demo_small"}));
        add(new JLabel("Seed:"));
        add(new JSpinner(new SpinnerNumberModel(42, 0, 999999, 1)));

        ButtonGroup modeGroup = new ButtonGroup();
        JRadioButton rbProp = new JRadioButton("Proposed", true);
        JRadioButton rbBase = new JRadioButton("Baseline");
        JRadioButton rbCmp  = new JRadioButton("Compare");
        modeGroup.add(rbProp); modeGroup.add(rbBase); modeGroup.add(rbCmp);
        add(rbProp); add(rbBase); add(rbCmp);

        add(new JButton("Play"));
        add(new JButton("Step +1"));
        add(new JButton("Reset"));

        add(new JLabel("Speed:"));
        JSlider speed = new JSlider(1, 50, 10);
        speed.setPreferredSize(new Dimension(100, 24));
        add(speed);

        add(tickLabel);
        add(validatorBadge);
    }

    public void updateTick(int tick) {
        tickLabel.setText(String.format("TICK: %04d", tick));
    }
}
