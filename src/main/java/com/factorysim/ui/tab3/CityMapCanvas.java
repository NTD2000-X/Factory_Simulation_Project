package com.factorysim.ui.tab3;

import com.factorysim.core.model.CityEdge;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.Route;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TramLine;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.CityRoutingEngineImpl;
import com.factorysim.part3.FifoCostModel;
import com.factorysim.part3.TramSchedule;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Line2D;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * [M3] Interactive mini-city map canvas with:
 *  - Bidirectional street status rendering & hover tooltips (shows worst state across u->v & v->u)
 *  - Smooth per-tick vehicle interpolation along edges (no frozen jumps)
 *  - Clean single last pre-reroute dashed trail vs. solid active detour (no spaghetti buildup)
 *  - Animated tram tracks & crossing signals (Blocked = red-framed cyan box, Warning = amber, Clear = cyan)
 *  - Click-on-road Jam / Close-Reopen modes, Explored A* Frontier overlay, pan/zoom & tooltips
 */
public class CityMapCanvas extends JPanel {
    public enum ClickMode {
        INSPECT,
        ADD_JAM,
        TOGGLE_CLOSURE
    }

    private static final Color[] VAN_COLORS = {
            new Color(0x2563EB), // Blue
            new Color(0x7C3AED), // Violet
            new Color(0xDB2777), // Pink
            new Color(0x0D9488)  // Teal
    };

    private CityRoutingEngineImpl engine;
    private int currentTick = 0;
    private boolean showExploredFrontier = false;
    private ClickMode clickMode = ClickMode.INSPECT;
    private Consumer<CityEdge> edgeClickListener;
    private int highlightedEdgeId = -1;

    // Pan & zoom state
    private double zoom = 1.0;
    private double panX = 0.0;
    private double panY = 0.0;
    private Point lastDragPoint;

    // Hover state
    private CityEdge hoveredEdge;
    private CityNode hoveredNode;
    private Point mouseScreenPos;

    private final Map<Integer, Point> screenCoords = new HashMap<>();

    public CityMapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);

        MouseAdapter mouseHandler = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON3 || e.getButton() == MouseEvent.BUTTON2) {
                    lastDragPoint = e.getPoint();
                } else if (e.getButton() == MouseEvent.BUTTON1) {
                    updateHover(e.getPoint());
                    if (hoveredEdge != null && edgeClickListener != null && clickMode != ClickMode.INSPECT) {
                        edgeClickListener.accept(hoveredEdge);
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                lastDragPoint = null;
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (lastDragPoint != null) {
                    panX += e.getX() - lastDragPoint.x;
                    panY += e.getY() - lastDragPoint.y;
                    lastDragPoint = e.getPoint();
                    repaint();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                mouseScreenPos = e.getPoint();
                updateHover(e.getPoint());
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                double factor = (e.getWheelRotation() < 0) ? 1.15 : (1.0 / 1.15);
                zoom = Math.max(0.5, Math.min(3.5, zoom * factor));
                repaint();
            }
        };

        addMouseListener(mouseHandler);
        addMouseMotionListener(mouseHandler);
        addMouseWheelListener(mouseHandler);
    }

    public void setEngine(CityRoutingEngineImpl engine) {
        this.engine = engine;
        this.highlightedEdgeId = -1;
        repaint();
    }

    public void setCurrentTick(int tick) {
        this.currentTick = tick;
        repaint();
    }

    public void setHighlightedEdgeId(int edgeId) {
        this.highlightedEdgeId = edgeId;
        repaint();
    }

    public void setShowExploredFrontier(boolean show) {
        this.showExploredFrontier = show;
        repaint();
    }

    public void setClickMode(ClickMode mode) {
        this.clickMode = mode;
        repaint();
    }

    public ClickMode getClickMode() {
        return clickMode;
    }

    public void setEdgeClickListener(Consumer<CityEdge> listener) {
        this.edgeClickListener = listener;
    }

    public void resetView() {
        zoom = 1.0;
        panX = 0.0;
        panY = 0.0;
        repaint();
    }

    private CityEdge findReverseEdge(CityGraph graph, CityEdge edge) {
        if (graph == null || edge == null) return null;
        for (CityEdge rev : graph.outgoing(edge.getTo())) {
            if (rev.getTo() == edge.getFrom()) {
                return rev;
            }
        }
        return null;
    }

    private void updateHover(Point p) {
        hoveredNode = null;
        hoveredEdge = null;
        if (engine == null || screenCoords.isEmpty()) return;

        CityGraph graph = engine.getGraph();
        double bestNodeDist = 11.0;
        for (Map.Entry<Integer, Point> entry : screenCoords.entrySet()) {
            double d = p.distance(entry.getValue());
            if (d < bestNodeDist) {
                bestNodeDist = d;
                hoveredNode = graph.getNode(entry.getKey());
            }
        }
        if (hoveredNode != null && clickMode == ClickMode.INSPECT) return;

        double bestEdgeDist = 9.0;
        CityEdge chosen = null;
        for (CityEdge e : graph.getEdges().values()) {
            Point p1 = screenCoords.get(e.getFrom());
            Point p2 = screenCoords.get(e.getTo());
            if (p1 == null || p2 == null) continue;
            double d = Line2D.ptSegDist(p1.x, p1.y, p2.x, p2.y, p.x, p.y);
            if (d < bestEdgeDist - 0.5) {
                bestEdgeDist = d;
                chosen = e;
            } else if (chosen != null && Math.abs(d - bestEdgeDist) <= 0.5) {
                // Prefer closed or jammed twin edge when both directions overlap identically
                if (e.isClosed() && !chosen.isClosed()) {
                    chosen = e;
                } else if (!chosen.isClosed()
                        && engine.getCostModel().trafficMultiplier(e, currentTick)
                        > engine.getCostModel().trafficMultiplier(chosen, currentTick)) {
                    chosen = e;
                }
            }
        }
        hoveredEdge = chosen;
        if (hoveredEdge != null && clickMode != ClickMode.INSPECT) {
            hoveredNode = null;
        }
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (engine == null || engine.getGraph() == null || engine.getGraph().getNodes().isEmpty()) {
            g2.setColor(ThemePalette.M3_INDIGO);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g2.drawString("[Tab 3 — Member 3] Click 'Load demo_small City' to launch Routing, Traffic & Tram Simulation", 28, 42);
            return;
        }

        CityGraph graph = engine.getGraph();
        FifoCostModel costModel = engine.getCostModel();
        TramSchedule tramSchedule = costModel.getTramSchedule();

        computeScreenCoordinates(graph);

        // 1. Explored A* Frontier overlay (optional)
        if (showExploredFrontier) {
            Set<Integer> explored = engine.getLastExploredNodes();
            g2.setColor(new Color(37, 99, 235, 50));
            for (int nodeId : explored) {
                Point pt = screenCoords.get(nodeId);
                if (pt != null) {
                    g2.fillOval(pt.x - 10, pt.y - 10, 20, 20);
                }
            }
        }

        // 2. Tram tracks (translucent cyan corridors)
        g2.setStroke(new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g2.setColor(new Color(6, 182, 212, 85));
        for (TramLine line : graph.getTramLines()) {
            List<Integer> crossings = line.crossingNodes();
            for (int i = 0; i + 1 < crossings.size(); i++) {
                Point p1 = screenCoords.get(crossings.get(i));
                Point p2 = screenCoords.get(crossings.get(i + 1));
                if (p1 != null && p2 != null) {
                    g2.drawLine(p1.x, p1.y, p2.x, p2.y);
                }
            }
        }

        // 3. Road edges: pass 1 free/moderate, pass 2 jams/closures on top
        Stroke normalStroke = new BasicStroke(1.5f);
        Stroke arterialStroke = new BasicStroke(2.3f);
        Stroke jamStroke = new BasicStroke(4.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        Stroke closedStroke = new BasicStroke(3.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                10.0f, new float[]{5.0f, 4.0f}, 0.0f);

        for (CityEdge e : graph.getEdges().values()) {
            if (e.isClosed()) continue;
            double mult = costModel.trafficMultiplier(e, currentTick);
            if (mult > 1.8) continue;
            Point p1 = screenCoords.get(e.getFrom());
            Point p2 = screenCoords.get(e.getTo());
            if (p1 == null || p2 == null) continue;
            g2.setColor(mult > 1.15 ? ThemePalette.ROAD_MOD : ThemePalette.ROAD_FREE);
            g2.setStroke(e.getRoadClass() == 1 ? arterialStroke : normalStroke);
            g2.drawLine(p1.x, p1.y, p2.x, p2.y);
        }

        for (CityEdge e : graph.getEdges().values()) {
            Point p1 = screenCoords.get(e.getFrom());
            Point p2 = screenCoords.get(e.getTo());
            if (p1 == null || p2 == null) continue;

            if (e.isClosed()) {
                g2.setColor(new Color(0x0F172A));
                g2.setStroke(closedStroke);
                g2.drawLine(p1.x, p1.y, p2.x, p2.y);
                int mx = (p1.x + p2.x) / 2;
                int my = (p1.y + p2.y) / 2;
                g2.setColor(ThemePalette.ROAD_JAM);
                g2.setStroke(new BasicStroke(2.4f));
                g2.drawLine(mx - 5, my - 5, mx + 5, my + 5);
                g2.drawLine(mx - 5, my + 5, mx + 5, my - 5);
            } else {
                double mult = costModel.trafficMultiplier(e, currentTick);
                if (mult > 1.8) {
                    g2.setColor(ThemePalette.ROAD_JAM);
                    g2.setStroke(jamStroke);
                    g2.drawLine(p1.x, p1.y, p2.x, p2.y);
                }
            }

            if (e.getId() == highlightedEdgeId) {
                int mx = (p1.x + p2.x) / 2;
                int my = (p1.y + p2.y) / 2;
                g2.setColor(new Color(239, 68, 68, 220));
                g2.setStroke(new BasicStroke(2.5f));
                g2.drawOval(mx - 11, my - 11, 22, 22);
            }
        }

        // 4. Only the MOST RECENT pre-reroute dashed trail + active solid van routes + customer stop rings
        int vanIdx = 0;
        for (CityRoutingEngineImpl.ActiveDispatch dispatch : engine.getActiveDispatches().values()) {
            Color vanColor = VAN_COLORS[vanIdx % VAN_COLORS.length];
            vanIdx++;

            List<Route> prevRoutes = dispatch.getPreviousRoutes();
            if (!prevRoutes.isEmpty()) {
                g2.setColor(new Color(vanColor.getRed(), vanColor.getGreen(), vanColor.getBlue(), 110));
                g2.setStroke(new BasicStroke(2.0f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER,
                        10.0f, new float[]{6.0f, 5.0f}, 0.0f));
                drawRouteLegs(g2, prevRoutes.get(prevRoutes.size() - 1));
            }

            g2.setColor(vanColor);
            g2.setStroke(new BasicStroke(3.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            drawRouteLegs(g2, dispatch.getRoute());

            for (int stopNode : dispatch.getRoute().orderedStopNodes()) {
                Point sp = screenCoords.get(stopNode);
                if (sp != null) {
                    g2.setColor(Color.WHITE);
                    g2.fillOval(sp.x - 6, sp.y - 6, 12, 12);
                    g2.setColor(vanColor);
                    g2.setStroke(new BasicStroke(2.0f));
                    g2.drawOval(sp.x - 6, sp.y - 6, 12, 12);
                }
            }
        }

        // 5. Intersections, Factory Depot, and animated Tram Crossings
        g2.setStroke(new BasicStroke(1.5f));
        for (CityNode n : graph.getNodes().values()) {
            Point pt = screenCoords.get(n.id());
            if (pt == null) continue;

            if (n.isDepot()) {
                g2.setColor(ThemePalette.M3_INDIGO);
                g2.fillRect(pt.x - 8, pt.y - 8, 16, 16);
                g2.setColor(Color.WHITE);
                g2.drawRect(pt.x - 8, pt.y - 8, 16, 16);
                g2.setColor(ThemePalette.NAVY);
                g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
                g2.drawString("DEPOT", pt.x - 14, pt.y - 11);
            } else if (n.isTramCrossing()) {
                boolean blocked = tramSchedule.isBlockedAt(n.id(), currentTick);
                boolean warning = tramSchedule.isWarningAt(n.id(), currentTick, 3);
                if (blocked) {
                    g2.setColor(ThemePalette.TRAM_CYAN);
                    g2.fillRect(pt.x - 6, pt.y - 6, 12, 12);
                    g2.setColor(ThemePalette.ROAD_JAM);
                    g2.setStroke(new BasicStroke(2.2f));
                    g2.drawRect(pt.x - 7, pt.y - 7, 14, 14);
                    g2.setStroke(new BasicStroke(1.5f));
                } else if (warning) {
                    g2.setColor(ThemePalette.ROAD_MOD);
                    g2.fillOval(pt.x - 5, pt.y - 5, 10, 10);
                } else {
                    g2.setColor(ThemePalette.TRAM_CYAN);
                    g2.fillOval(pt.x - 4, pt.y - 4, 8, 8);
                }
            } else {
                g2.setColor(ThemePalette.NAVY);
                g2.fillOval(pt.x - 2, pt.y - 2, 4, 4);
            }
        }

        // 6. Moving Delivery Vans (smoothly interpolated along edges; red border if stalled/boxed in)
        vanIdx = 0;
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        for (CityRoutingEngineImpl.ActiveDispatch dispatch : engine.getActiveDispatches().values()) {
            Color vanColor = VAN_COLORS[vanIdx % VAN_COLORS.length];
            vanIdx++;
            Vehicle v = dispatch.getTrip().vehicle();
            Point pFrom = screenCoords.get(v.getCurrentNode());
            Point pTo = screenCoords.get(v.getNextNode());
            if (pFrom == null) continue;

            int vx = pFrom.x;
            int vy = pFrom.y;
            if (pTo != null && v.getCurrentNode() != v.getNextNode()) {
                int depart = dispatch.getEdgeDepartTick();
                int eta = v.getEtaNextNode();
                double span = Math.max(1.0, eta - depart);
                double frac = Math.max(0.0, Math.min(1.0, (currentTick - depart) / span));
                vx = (int) Math.round(pFrom.x + (pTo.x - pFrom.x) * frac);
                vy = (int) Math.round(pFrom.y + (pTo.y - pFrom.y) * frac);
            }

            boolean stalled = dispatch.getRoute().totalTravelTicks() == Integer.MAX_VALUE;
            g2.setColor(stalled ? ThemePalette.ROAD_JAM : vanColor);
            g2.fillRoundRect(vx - 16, vy - 9, 32, 18, 6, 6);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawRoundRect(vx - 16, vy - 9, 32, 18, 6, 6);
            g2.drawString(v.getCarId(), vx - 13, vy + 4);
        }

        // 7. Legend & Hover Tooltip
        drawLegend(g2);
        drawHoverTooltip(g2, graph, costModel, tramSchedule);
    }

    private void drawRouteLegs(Graphics2D g2, Route route) {
        if (route == null) return;
        for (RouteLeg leg : route.legs()) {
            List<Integer> path = leg.nodePath();
            for (int i = 0; i + 1 < path.size(); i++) {
                Point p1 = screenCoords.get(path.get(i));
                Point p2 = screenCoords.get(path.get(i + 1));
                if (p1 != null && p2 != null) {
                    g2.drawLine(p1.x, p1.y, p2.x, p2.y);
                }
            }
        }
    }

    private void computeScreenCoordinates(CityGraph graph) {
        screenCoords.clear();
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY;
        double minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (CityNode n : graph.getNodes().values()) {
            minX = Math.min(minX, n.x());
            maxX = Math.max(maxX, n.x());
            minY = Math.min(minY, n.y());
            maxY = Math.max(maxY, n.y());
        }

        int pad = 42;
        int w = Math.max(120, getWidth() - 2 * pad);
        int h = Math.max(120, getHeight() - 2 * pad);
        double spanX = Math.max(1.0, maxX - minX);
        double spanY = Math.max(1.0, maxY - minY);
        double centerX = getWidth() / 2.0;
        double centerY = getHeight() / 2.0;

        for (CityNode n : graph.getNodes().values()) {
            double rawX = pad + ((n.x() - minX) / spanX) * w;
            double rawY = pad + ((n.y() - minY) / spanY) * h;
            int sx = (int) Math.round(centerX + (rawX - centerX) * zoom + panX);
            int sy = (int) Math.round(centerY + (rawY - centerY) * zoom + panY);
            screenCoords.put(n.id(), new Point(sx, sy));
        }
    }

    private void drawLegend(Graphics2D g2) {
        int lx = 14;
        int ly = getHeight() - 108;
        g2.setColor(new Color(255, 255, 255, 235));
        g2.fillRoundRect(lx, ly, 285, 94, 8, 8);
        g2.setColor(ThemePalette.BORDER);
        g2.setStroke(new BasicStroke(1.0f));
        g2.drawRoundRect(lx, ly, 285, 94, 8, 8);

        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("City Legend (Tick " + currentTick + " | Click: " + clickMode + ")", lx + 8, ly + 15);

        g2.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 10));
        g2.setColor(ThemePalette.ROAD_FREE);
        g2.fillRect(lx + 8, ly + 23, 12, 4);
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("Free Flow", lx + 25, ly + 28);

        g2.setColor(ThemePalette.ROAD_JAM);
        g2.fillRect(lx + 92, ly + 23, 12, 4);
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("Jam (>1.8x) | Red X = Closed", lx + 109, ly + 28);

        g2.setColor(ThemePalette.TRAM_CYAN);
        g2.fillRect(lx + 10, ly + 37, 9, 9);
        g2.setColor(ThemePalette.ROAD_JAM);
        g2.drawRect(lx + 10, ly + 37, 9, 9);
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("Tram Blocked", lx + 25, ly + 46);

        g2.setColor(VAN_COLORS[0]);
        g2.drawLine(lx + 108, ly + 42, lx + 124, ly + 42);
        g2.setColor(ThemePalette.NAVY);
        g2.drawString("Solid=Active, Dash=Prev", lx + 128, ly + 46);

        g2.setColor(Color.DARK_GRAY);
        g2.drawString("Wheel: Zoom | Right-Drag: Pan", lx + 8, ly + 66);
        g2.drawString("Left-Click Road (Jam/Close): Both Directions", lx + 8, ly + 82);
    }

    private void drawHoverTooltip(Graphics2D g2, CityGraph graph, FifoCostModel costModel, TramSchedule tramSchedule) {
        if (mouseScreenPos == null) return;
        String text = null;
        if (hoveredNode != null) {
            if (hoveredNode.isTramCrossing()) {
                int wait = tramSchedule.tramWaitTicks(hoveredNode.id(), currentTick);
                TramLine line = tramSchedule.getLineAtCrossing(hoveredNode.id());
                String lineId = (line != null) ? line.lineId() : "TRAM";
                text = String.format("Node #%d [Tram %s] | Wait now: %d ticks", hoveredNode.id(), lineId, wait);
            } else if (hoveredNode.isDepot()) {
                text = String.format("Node #%d [Factory Depot] (%.0f, %.0f)", hoveredNode.id(), hoveredNode.x(), hoveredNode.y());
            } else {
                text = String.format("Node #%d (%.0f, %.0f)", hoveredNode.id(), hoveredNode.x(), hoveredNode.y());
            }
        } else if (hoveredEdge != null) {
            CityEdge rev = findReverseEdge(graph, hoveredEdge);
            boolean closed = hoveredEdge.isClosed() || (rev != null && rev.isClosed());
            double m1 = costModel.trafficMultiplier(hoveredEdge, currentTick);
            double m2 = (rev != null) ? costModel.trafficMultiplier(rev, currentTick) : 1.0;
            double mult = Math.max(m1, m2);
            int dynTicks = closed ? Integer.MAX_VALUE : costModel.edgeTravelTicks(hoveredEdge, currentTick);
            String dir = (rev != null) ? "<->" : "->";
            String status = closed ? "CLOSED (both ways)" : String.format("%.1fx (%d ticks)", mult, dynTicks);
            text = String.format("Street (%d %s %d, #%d) | %s",
                    hoveredEdge.getFrom(), dir, hoveredEdge.getTo(), hoveredEdge.getId(), status);
        }

        if (text == null) return;
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        int boxW = g2.getFontMetrics().stringWidth(text) + 14;
        int tx = Math.min(getWidth() - boxW - 10, mouseScreenPos.x + 12);
        int ty = Math.max(24, mouseScreenPos.y - 10);
        g2.setColor(new Color(15, 23, 42, 230));
        g2.fillRoundRect(tx, ty - 15, boxW, 22, 6, 6);
        g2.setColor(Color.WHITE);
        g2.drawString(text, tx + 7, ty);
    }
}
