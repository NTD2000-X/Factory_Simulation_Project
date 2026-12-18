package com.factorysim.ui.tab2;

import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * [M2-3.3] Animated multi-picker warehouse aisle routing canvas:
 *  - Renders 24x16 grid, zone-tinted shelves, dispatch dock, blocked aisles (red X)
 *  - Renders P1/P2/P3 circles with load badges, solid walked trails, dotted planned tours,
 *    and dashed pre-replan paths after blocked-aisle/rush replanning
 *  - Supports wheel zoom, right-drag pan, hover tooltips, and click-to-block aisle mode
 */
public class PickerCanvas extends JPanel {
    private static final Color[] PICKER_COLORS = {
            new Color(0x2563EB), // P1 Blue
            new Color(0xD97706), // P2 Amber
            new Color(0x7C3AED), // P3 Indigo
            new Color(0x0F766E)  // P4 Teal
    };

    private static final Color[] ZONE_COLORS = {
            new Color(0xCCFBF1), // Zone 0 GENERAL
            new Color(0xDBEAFE), // Zone 1 COLD
            new Color(0xFEF3C7), // Zone 2 FRAGILE
            new Color(0xF3E8FF)  // Zone 3 HEAVY
    };

    private FulfillmentEngineImpl engine;
    private boolean blockAisleMode = false;
    private Consumer<GridPos> aisleClickListener;

    private double zoom = 1.0;
    private double panX = 0.0;
    private double panY = 0.0;
    private Point lastDrag;
    private Point mousePos;
    private GridPos hoveredCell;

    // Cached render transform for hit-testing
    private int originX = 24;
    private int originY = 24;
    private int tileSize = 26;

    public PickerCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);

        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (e.getButton() == MouseEvent.BUTTON3 || e.getButton() == MouseEvent.BUTTON2) {
                    lastDrag = e.getPoint();
                } else if (e.getButton() == MouseEvent.BUTTON1 && blockAisleMode && aisleClickListener != null) {
                    GridPos cell = screenToGrid(e.getPoint());
                    if (cell != null) {
                        aisleClickListener.accept(cell);
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) { lastDrag = null; }

            @Override
            public void mouseDragged(MouseEvent e) {
                if (lastDrag != null) {
                    panX += e.getX() - lastDrag.x;
                    panY += e.getY() - lastDrag.y;
                    lastDrag = e.getPoint();
                    repaint();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                mousePos = e.getPoint();
                hoveredCell = screenToGrid(e.getPoint());
                repaint();
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                double factor = (e.getWheelRotation() < 0) ? 1.12 : (1.0 / 1.12);
                zoom = Math.max(0.6, Math.min(2.8, zoom * factor));
                repaint();
            }
        };

        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
    }

    public void setEngine(FulfillmentEngineImpl engine) {
        this.engine = engine;
        repaint();
    }

    public void setBlockAisleMode(boolean enabled) {
        this.blockAisleMode = enabled;
        repaint();
    }

    public boolean isBlockAisleMode() {
        return blockAisleMode;
    }

    public void setAisleClickListener(Consumer<GridPos> listener) {
        this.aisleClickListener = listener;
    }

    public void resetView() {
        zoom = 1.0;
        panX = 0.0;
        panY = 0.0;
        repaint();
    }

    private GridPos screenToGrid(Point p) {
        if (engine == null || tileSize <= 0) return null;
        WarehouseGrid grid = engine.getInboundEngine().getWarehouseGrid();
        int col = (p.x - originX) / tileSize;
        int row = (p.y - originY) / tileSize;
        if (p.x < originX || p.y < originY) return null;
        GridPos cell = new GridPos(row, col);
        return grid.inBounds(cell) ? cell : null;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (engine == null) {
            g2.setColor(ThemePalette.M2_AMBER);
            g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 14));
            g2.drawString("[Tab 2 — Member 2] Click 'Load Standalone Sample' to launch Multi-Picker & LIFO Simulation", 24, 40);
            return;
        }

        WarehouseGrid grid = engine.getInboundEngine().getWarehouseGrid();
        int rows = grid.getRows();
        int cols = grid.getCols();

        int usableW = Math.max(200, getWidth() - 48);
        int usableH = Math.max(200, getHeight() - 88);
        int baseTile = Math.max(14, Math.min(usableW / cols, usableH / rows));
        tileSize = Math.max(12, (int) Math.round(baseTile * zoom));
        originX = (getWidth() - cols * tileSize) / 2 + (int) Math.round(panX);
        originY = (getHeight() - 44 - rows * tileSize) / 2 + (int) Math.round(panY);

        Map<GridPos, ShelfSlot> shelfByPos = new HashMap<>();
        for (ShelfSlot s : grid.getShelves()) {
            shelfByPos.put(s.getPos(), s);
        }

        Set<GridPos> activeTargetTiles = new HashSet<>();
        for (Picker p : engine.getPickers()) {
            for (StockAllocation stop : p.getRemainingStops()) {
                activeTargetTiles.add(stop.accessTile());
            }
        }

        // 1. Draw Warehouse Tiles (Walkable Aisles, Shelves, Walls, Blocked Aisles, Dock)
        GridPos dock = grid.getDockPos();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                GridPos cell = new GridPos(r, c);
                int x = originX + c * tileSize;
                int y = originY + r * tileSize;

                ShelfSlot shelf = shelfByPos.get(cell);
                if (shelf != null) {
                    g2.setColor(ZONE_COLORS[Math.floorMod(shelf.getZoneId(), ZONE_COLORS.length)]);
                    g2.fillRect(x + 1, y + 1, tileSize - 2, tileSize - 2);
                    g2.setColor(ThemePalette.M1_TEAL);
                    g2.drawRect(x + 1, y + 1, tileSize - 2, tileSize - 2);
                } else if (grid.getBlockedCells().contains(cell)) {
                    boolean isOuterWall = (r == 0 || r == rows - 1 || c == 0 || c == cols - 1);
                    g2.setColor(isOuterWall ? new Color(0x334155) : new Color(0x1E293B));
                    g2.fillRect(x, y, tileSize, tileSize);
                    if (!isOuterWall) {
                        g2.setColor(ThemePalette.ROAD_JAM);
                        g2.setStroke(new BasicStroke(2.0f));
                        g2.drawLine(x + 4, y + 4, x + tileSize - 4, y + tileSize - 4);
                        g2.drawLine(x + 4, y + tileSize - 4, x + tileSize - 4, y + 4);
                        g2.setStroke(new BasicStroke(1.0f));
                    }
                } else {
                    g2.setColor(activeTargetTiles.contains(cell) ? new Color(0xFEF08A) : Color.WHITE);
                    g2.fillRect(x, y, tileSize, tileSize);
                    g2.setColor(ThemePalette.GRID_LINE);
                    g2.drawRect(x, y, tileSize, tileSize);
                }
            }
        }

        // Highlight Dispatch Dock
        int dx = originX + dock.col() * tileSize;
        int dy = originY + dock.row() * tileSize;
        g2.setColor(new Color(0xD1FAE5));
        g2.fillRect(dx + 1, dy + 1, tileSize - 2, tileSize - 2);
        g2.setColor(ThemePalette.M1_TEAL);
        g2.setStroke(new BasicStroke(2.2f));
        g2.drawRect(dx + 1, dy + 1, tileSize - 2, tileSize - 2);
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, Math.max(8, tileSize / 3)));
        g2.drawString("DOCK", dx + 2, dy + tileSize / 2 + 4);

        // 2. Draw Picker Trails (Pre-replan dashed, Active planned dotted, Walked solid)
        List<Picker> pickers = engine.getPickers();
        for (int idx = 0; idx < pickers.size(); idx++) {
            Picker p = pickers.get(idx);
            Color col = PICKER_COLORS[idx % PICKER_COLORS.length];

            // Pre-replan dashed trail (faint)
            List<GridPos> prevPath = engine.getPreviousTilePath(p.getPickerId());
            if (prevPath.size() >= 2) {
                g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), 95));
                g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10.0f, new float[]{5.0f, 5.0f}, 0.0f));
                drawTilePolyline(g2, prevPath, idx * 2 - 2);
            }

            // Active remaining planned route (dotted)
            List<GridPos> activePath = engine.getCurrentTilePath(p.getPickerId());
            int cursor = engine.getActivePathCursor(p.getPickerId());
            if (activePath.size() >= 2 && cursor < activePath.size() - 1) {
                g2.setColor(new Color(col.getRed(), col.getGreen(), col.getBlue(), 190));
                g2.setStroke(new BasicStroke(2.2f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10.0f, new float[]{3.0f, 5.0f}, 0.0f));
                drawTilePolyline(g2, activePath.subList(cursor, activePath.size()), idx * 2 - 2);
            }

            // Solid walked history
            List<GridPos> walked = engine.getWalkedHistory(p.getPickerId());
            if (walked.size() >= 2) {
                g2.setColor(col);
                g2.setStroke(new BasicStroke(2.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                drawTilePolyline(g2, walked, idx * 2 - 2);
            }
        }

        // 3. Draw Picker Agents + Load Badges
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        for (int idx = 0; idx < pickers.size(); idx++) {
            Picker p = pickers.get(idx);
            Color col = PICKER_COLORS[idx % PICKER_COLORS.length];
            int cx = originX + p.getCurrentPos().col() * tileSize + tileSize / 2;
            int cy = originY + p.getCurrentPos().row() * tileSize + tileSize / 2;
            int r = Math.max(8, tileSize / 2 - 2);

            g2.setColor(col);
            g2.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(1.8f));
            g2.drawOval(cx - r, cy - r, 2 * r, 2 * r);

            String badge = p.getPickerId() + " " + p.getCurrentLoad() + "/" + p.getCarryCap();
            g2.setColor(new Color(15, 23, 42, 215));
            int bw = g2.getFontMetrics().stringWidth(badge) + 8;
            g2.fillRoundRect(cx - bw / 2, cy - r - 16, bw, 14, 4, 4);
            g2.setColor(Color.WHITE);
            g2.drawString(badge, cx - bw / 2 + 4, cy - r - 5);
        }

        // 4. Legend & Hover Tooltip
        drawLegend(g2);
        drawTooltip(g2, grid, shelfByPos);
    }

    private void drawTilePolyline(Graphics2D g2, List<GridPos> path, int offsetPx) {
        for (int i = 0; i + 1 < path.size(); i++) {
            GridPos a = path.get(i);
            GridPos b = path.get(i + 1);
            int x1 = originX + a.col() * tileSize + tileSize / 2 + offsetPx;
            int y1 = originY + a.row() * tileSize + tileSize / 2 + offsetPx;
            int x2 = originX + b.col() * tileSize + tileSize / 2 + offsetPx;
            int y2 = originY + b.row() * tileSize + tileSize / 2 + offsetPx;
            g2.drawLine(x1, y1, x2, y2);
        }
    }

    private void drawLegend(Graphics2D g2) {
        int lx = 12;
        int ly = getHeight() - 40;
        g2.setColor(new Color(255, 255, 255, 235));
        g2.fillRoundRect(lx, ly, 470, 28, 6, 6);
        g2.setColor(ThemePalette.BORDER);
        g2.setStroke(new BasicStroke(1.0f));
        g2.drawRoundRect(lx, ly, 470, 28, 6, 6);

        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 10));
        g2.setColor(ThemePalette.NAVY);
        String modeStr = blockAisleMode ? "CLICK AISLE TO BLOCK (ON)" : "Inspect Mode";
        g2.drawString("P1=Blue | P2=Amber | Yellow=Target Pick | Red X=Blocked Aisle | " + modeStr, lx + 10, ly + 18);
    }

    private void drawTooltip(Graphics2D g2, WarehouseGrid grid, Map<GridPos, ShelfSlot> shelfByPos) {
        if (mousePos == null || hoveredCell == null) return;
        String text;
        ShelfSlot shelf = shelfByPos.get(hoveredCell);
        if (shelf != null) {
            text = String.format("Shelf %s | Zone %d | Access (%d,%d)",
                    shelf.getSlotId(), shelf.getZoneId(), shelf.getAccessTile().row(), shelf.getAccessTile().col());
        } else if (hoveredCell.equals(grid.getDockPos())) {
            text = String.format("Dispatch Dock (%d,%d)", hoveredCell.row(), hoveredCell.col());
        } else if (grid.getBlockedCells().contains(hoveredCell)) {
            text = String.format("Blocked / Wall (%d,%d)", hoveredCell.row(), hoveredCell.col());
        } else {
            text = String.format("Aisle (%d,%d) — Walkable", hoveredCell.row(), hoveredCell.col());
        }
        g2.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 11));
        int w = g2.getFontMetrics().stringWidth(text) + 14;
        int tx = Math.min(getWidth() - w - 8, mousePos.x + 12);
        int ty = Math.max(22, mousePos.y - 10);
        g2.setColor(new Color(15, 23, 42, 230));
        g2.fillRoundRect(tx, ty - 14, w, 20, 6, 6);
        g2.setColor(Color.WHITE);
        g2.drawString(text, tx + 7, ty);
    }
}
