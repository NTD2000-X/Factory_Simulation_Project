package com.factorysim.ui.tab3;

import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.Graphics;
import java.awt.Graphics2D;

/** [M3-1.3 / M3-3.3] Interactive 200-node city road graph, tram loops, and TD-A* explored frontier canvas. */
public class CityMapCanvas extends JPanel {
    public CityMapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setColor(ThemePalette.M3_INDIGO);
        g2.drawString("[Tab 3 Canvas — Member 3] Mini-City Road Graph, Live Traffic & Trams (TODO M3-1.3)", 24, 36);
    }
}
