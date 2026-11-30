package com.factorysim.ui.tab3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.part3.CityGraph;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

/** [M3-1.3 / M3-3.3] Interactive city road graph, tram crossings, and routing canvas. */
public class CityMapCanvas extends JPanel {
    private CityGraph graph;

    public CityMapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
    }

    public void setGraph(CityGraph graph) {
        this.graph = graph;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (graph == null || graph.getNodes().isEmpty()) {
            g2.setColor(ThemePalette.M3_INDIGO);
            g2.drawString("[Tab 3 — Member 3] City Graph Ready (Load scenario to render nodes & trams)", 24, 36);
            return;
        }

        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (CityNode n : graph.getNodes().values()) {
            minX = Math.min(minX, n.x());
            maxX = Math.max(maxX, n.x());
            minY = Math.min(minY, n.y());
            maxY = Math.max(maxY, n.y());
        }

        int pad = 36;
        int w = Math.max(100, getWidth() - 2 * pad);
        int h = Math.max(100, getHeight() - 2 * pad);
        double spanX = Math.max(1.0, maxX - minX);
        double spanY = Math.max(1.0, maxY - minY);

        g2.setStroke(new BasicStroke(1.2f));
        for (CityEdge e : graph.getEdges().values()) {
            CityNode u = graph.getNode(e.getFrom());
            CityNode v = graph.getNode(e.getTo());
            if (u == null || v == null) continue;
            int x1 = pad + (int) (((u.x() - minX) / spanX) * w);
            int y1 = pad + (int) (((u.y() - minY) / spanY) * h);
            int x2 = pad + (int) (((v.x() - minX) / spanX) * w);
            int y2 = pad + (int) (((v.y() - minY) / spanY) * h);
            g2.setColor(e.isClosed() ? ThemePalette.ROAD_JAM : ThemePalette.BORDER);
            g2.drawLine(x1, y1, x2, y2);
        }

        for (CityNode n : graph.getNodes().values()) {
            int cx = pad + (int) (((n.x() - minX) / spanX) * w);
            int cy = pad + (int) (((n.y() - minY) / spanY) * h);
            if (n.isDepot()) {
                g2.setColor(ThemePalette.M3_INDIGO);
                g2.fillRect(cx - 5, cy - 5, 10, 10);
            } else if (n.isTramCrossing()) {
                g2.setColor(ThemePalette.TRAM_CYAN);
                g2.fillOval(cx - 4, cy - 4, 8, 8);
            } else {
                g2.setColor(ThemePalette.NAVY);
                g2.fillOval(cx - 2, cy - 2, 4, 4);
            }
        }
    }
}