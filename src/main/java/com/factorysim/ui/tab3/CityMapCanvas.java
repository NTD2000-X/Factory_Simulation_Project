package com.factorysim.ui.tab3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.util.List;

/**
 * [M3-Week5] 2D Java2D canvas rendering the city road graph, tram crossings,
 * active vehicle routes, and moving delivery vans.
 */
public class CityMapCanvas extends JPanel {
    private CityRoutingEngineImpl engine;
    private int currentTick = 0;

    public CityMapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
    }

    public void setEngine(CityRoutingEngineImpl engine) {
        this.engine = engine;
        repaint();
    }

    public void setCurrentTick(int tick) {
        this.currentTick = tick;
        repaint();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (engine == null) {
            g2.setColor(ThemePalette.M3_INDIGO);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g2.drawString("[Tab 3 — Member 3] Click 'Load demo_small City' to launch Routing & Traffic Simulation", 24, 40);
            return;
        }

        CityGraph graph = engine.getGraph();
        if (graph.getNodes().isEmpty()) return;

        double minX = Double.MAX_VALUE, maxX = -Double.MAX_VALUE;
        double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
        for (CityNode n : graph.getNodes().values()) {
            minX = Math.min(minX, n.x());
            maxX = Math.max(maxX, n.x());
            minY = Math.min(minY, n.y());
            maxY = Math.max(maxY, n.y());
        }

        int pad = 44;
        double spanX = Math.max(1.0, maxX - minX);
        double spanY = Math.max(1.0, maxY - minY);
        double scale = Math.min((getWidth() - 2.0 * pad) / spanX, (getHeight() - 2.0 * pad) / spanY);

        // 1. Draw edges colored by live traffic multiplier / closure
        for (CityEdge e : graph.getEdges().values()) {
            CityNode u = graph.getNode(e.getFrom());
            CityNode v = graph.getNode(e.getTo());
            if (u == null || v == null) continue;

            int x1 = pad + (int) Math.round((u.x() - minX) * scale);
            int y1 = pad + (int) Math.round((u.y() - minY) * scale);
            int x2 = pad + (int) Math.round((v.x() - minX) * scale);
            int y2 = pad + (int) Math.round((v.y() - minY) * scale);

            if (e.isClosed()) {
                g2.setColor(ThemePalette.ROAD_JAM);
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10f, new float[]{6f, 6f}, 0f));
            } else {
                double mult = engine.getCostModel().trafficMultiplier(e, currentTick);
                g2.setColor(mult >= 2.0 ? ThemePalette.ROAD_JAM
                        : (mult > 1.05 ? ThemePalette.ROAD_MOD : ThemePalette.ROAD_FREE));
                g2.setStroke(new BasicStroke(1.8f));
            }
            g2.drawLine(x1, y1, x2, y2);
        }

        // 2. Highlight active vehicle routes
        g2.setColor(ThemePalette.M3_INDIGO);
        g2.setStroke(new BasicStroke(3.2f));
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            List<Integer> path = d.getFullNodePath();
            for (int i = 0; i + 1 < path.size(); i++) {
                CityNode u = graph.getNode(path.get(i));
                CityNode v = graph.getNode(path.get(i + 1));
                if (u == null || v == null) continue;
                int x1 = pad + (int) Math.round((u.x() - minX) * scale);
                int y1 = pad + (int) Math.round((u.y() - minY) * scale);
                int x2 = pad + (int) Math.round((v.x() - minX) * scale);
                int y2 = pad + (int) Math.round((v.y() - minY) * scale);
                g2.drawLine(x1, y1, x2, y2);
            }
        }

        // 3. Draw nodes (depot, tram crossings, intersections)
        for (CityNode n : graph.getNodes().values()) {
            int x = pad + (int) Math.round((n.x() - minX) * scale);
            int y = pad + (int) Math.round((n.y() - minY) * scale);
            if (n.isDepot()) {
                g2.setColor(ThemePalette.NAVY);
                g2.fillRect(x - 8, y - 8, 16, 16);
                g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
                g2.drawString("DEPOT", x - 16, y - 12);
            } else if (n.isTramCrossing()) {
                g2.setColor(ThemePalette.TRAM_CYAN);
                g2.fillOval(x - 6, y - 6, 12, 12);
            } else {
                g2.setColor(Color.WHITE);
                g2.fillOval(x - 4, y - 4, 8, 8);
                g2.setColor(ThemePalette.NAVY);
                g2.drawOval(x - 4, y - 4, 8, 8);
            }
        }

        // 4. Draw moving delivery vans
        for (CityRoutingEngineImpl.ActiveDispatch d : engine.getActiveDispatches().values()) {
            Vehicle v = d.getTrip().vehicle();
            CityNode cur = graph.getNode(v.getCurrentNode());
            if (cur == null) continue;
            int x = pad + (int) Math.round((cur.x() - minX) * scale);
            int y = pad + (int) Math.round((cur.y() - minY) * scale);
            g2.setColor(ThemePalette.M3_INDIGO);
            g2.fillOval(x - 9, y - 9, 18, 18);
            g2.setColor(Color.WHITE);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 9));
            g2.drawString(v.getCarId(), x - 12, y - 12);
        }
    }
}