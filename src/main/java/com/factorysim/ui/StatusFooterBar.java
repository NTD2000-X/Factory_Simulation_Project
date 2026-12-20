package com.factorysim.ui;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;

/** Fixed 28px bottom status bar showing cursor coordinates, seed, and JVM heap. */
public class StatusFooterBar extends JPanel {
    private final JLabel leftStatus = new JLabel("  Ready | Hover canvas to inspect objects");
    private final JLabel rightStatus = new JLabel("Seed: 42  |  Java 21 Swing  ");

    public StatusFooterBar() {
        setPreferredSize(new Dimension(1440, 28));
        setLayout(new BorderLayout());
        setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, ThemePalette.BORDER));
        add(leftStatus, BorderLayout.WEST);
        add(rightStatus, BorderLayout.EAST);
    }

    public void setCursorStatus(String text) {
        leftStatus.setText("  " + text);
    }

    public void setSeed(long seed) {
        rightStatus.setText("Seed: " + seed + "  |  Java 21 Swing  ");
    }
}
