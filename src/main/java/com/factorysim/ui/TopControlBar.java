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
    private final JComboBox<String> scenarioCombo = new JComboBox<>(new String[]{"demo_small"});
    private final JSpinner seedSpinner = new JSpinner(new SpinnerNumberModel(42, 0, 999999, 1));
    private final JRadioButton rbProposed = new JRadioButton("Proposed", true);
    private final JRadioButton rbBaseline = new JRadioButton("Baseline");
    private final JRadioButton rbCompare = new JRadioButton("Compare");
    private final JButton playPauseBtn = new JButton("Play");
    private final JButton stepBtn = new JButton("Step +1");
    private final JButton resetBtn = new JButton("Reset");
    private final JSlider speedSlider = new JSlider(1, 50, 10);
    private final JLabel tickLabel = new JLabel("TICK: 0000");
    private final JLabel validatorBadge = new JLabel("VALIDATOR: READY");

    public TopControlBar() {
        setPreferredSize(new Dimension(1440, 52));
        setLayout(new FlowLayout(FlowLayout.LEFT, 10, 10));
        setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, ThemePalette.BORDER));

        add(new JLabel("Scenario:"));
        add(scenarioCombo);
        add(new JLabel("Seed:"));
        add(seedSpinner);

        ButtonGroup modeGroup = new ButtonGroup();
        modeGroup.add(rbProposed);
        modeGroup.add(rbBaseline);
        modeGroup.add(rbCompare);
        add(rbProposed);
        add(rbBaseline);
        add(rbCompare);

        add(playPauseBtn);
        add(stepBtn);
        add(resetBtn);

        add(new JLabel("Speed:"));
        speedSlider.setPreferredSize(new Dimension(100, 24));
        add(speedSlider);

        add(tickLabel);
        add(validatorBadge);
    }

    public void updateTick(int tick) {
        tickLabel.setText(String.format("TICK: %04d", tick));
    }

    public void setValidatorStatus(String text) {
        validatorBadge.setText(text);
    }

    public JButton getPlayPauseBtn() { return playPauseBtn; }
    public JButton getStepBtn() { return stepBtn; }
    public JButton getResetBtn() { return resetBtn; }
    public JSlider getSpeedSlider() { return speedSlider; }
    public JSpinner getSeedSpinner() { return seedSpinner; }
    public JRadioButton getRbProposed() { return rbProposed; }
    public JRadioButton getRbBaseline() { return rbBaseline; }
    public JRadioButton getRbCompare() { return rbCompare; }
}
