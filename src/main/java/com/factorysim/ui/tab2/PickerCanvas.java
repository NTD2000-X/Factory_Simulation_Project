package com.factorysim.ui.tab2;

import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** [M2-3.3] Animated multi-picker warehouse aisle path canvas. */
public class PickerCanvas extends JPanel {
    public PickerCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setColor(ThemePalette.M2_AMBER);
        g2.drawString("[Tab 2 Canvas — Member 2] Multi-Picker Aisle Routing & Blocked Aisle View (TODO M2-3.3)", 24, 36);
    }
}
