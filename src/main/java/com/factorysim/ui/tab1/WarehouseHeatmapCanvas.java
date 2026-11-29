package com.factorysim.ui.tab1;

import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** [M1-3.2] 2D Warehouse shelf fill-rate & popularity heatmap canvas. */
public class WarehouseHeatmapCanvas extends JPanel {
    public WarehouseHeatmapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("[Tab 1 Canvas — Member 1] Warehouse 24x16 Grid & Shelf Heatmap (TODO M1-3.2)", 24, 36);
    }
}
