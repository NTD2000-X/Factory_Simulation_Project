package com.factorysim.ui.tab1;

import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * [M1-3.2] Interactive 24x16 double-buffered warehouse heatmap canvas with live
 * animated crate-slotting BFS path from Dock -> Shelf, tooltips, and click-to-block-aisle.
 */
public class WarehouseHeatmapCanvas extends JPanel {
    private static final int TILE = 28;
    private static final int OFFSET_X = 24;
    private static final int OFFSET_Y = 24;
    private static final int[][] DIRS = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};

    private WarehouseGrid grid;
    private final Map<GridPos, ShelfSlot> shelfByPos = new HashMap<>();
    private boolean popularityMode = false;
    private boolean blockAisleMode = false;
    private Consumer<GridPos> onAisleClicked;

    // Live animation overlay state
    private List<GridPos> activeBfsPath = List.of();
    private GridPos highlightedShelfPos = null;
    private String lastPlacedBanner = "Click 'Load Standalone Sample' or 'Play' to animate inbound slotting";
    private int pendingQueueCount = 0;

    public WarehouseHeatmapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
        setPreferredSize(new Dimension(OFFSET_X * 2 + 24 * TILE, OFFSET_Y * 2 + 16 * TILE + 56));
        setToolTipText("");

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (!blockAisleMode || grid == null || onAisleClicked == null) return;
                GridPos pos = pixelToGrid(e.getX(), e.getY());
                if (pos != null && grid.isInside(pos) && !grid.isWall(pos) && !shelfByPos.containsKey(pos)
                        && !pos.equals(grid.getDockPos())) {
                    onAisleClicked.accept(pos);
                    repaint();
                }
            }
        });
    }

    public void setGrid(WarehouseGrid grid) {
        this.grid = grid;
        this.shelfByPos.clear();
        if (grid != null) {
            for (ShelfSlot s : grid.getShelves()) {
                shelfByPos.put(s.getPos(), s);
            }
            setPreferredSize(new Dimension(OFFSET_X * 2 + grid.getCols() * TILE, OFFSET_Y * 2 + grid.getRows() * TILE + 56));
            revalidate();
        }
        repaint();
    }

    public void animateSlotPlacement(ShelfSlot targetSlot, String banner, int remainingInQueue) {
        this.pendingQueueCount = Math.max(0, remainingInQueue);
        this.lastPlacedBanner = banner;
        if (grid != null && targetSlot != null) {
            this.highlightedShelfPos = targetSlot.getPos();
            this.activeBfsPath = computeBfsPath(grid, grid.getDockPos(), targetSlot.getAccessTile());
        } else {
            this.highlightedShelfPos = null;
            this.activeBfsPath = List.of();
        }
        repaint();
    }

    public void clearAnimation(int remainingInQueue, String banner) {
        this.activeBfsPath = List.of();
        this.highlightedShelfPos = null;
        this.pendingQueueCount = Math.max(0, remainingInQueue);
        this.lastPlacedBanner = banner;
        repaint();
    }

    public void setPopularityMode(boolean popularityMode) {
        this.popularityMode = popularityMode;
        repaint();
    }

    public void setBlockAisleMode(boolean blockAisleMode) {
        this.blockAisleMode = blockAisleMode;
        repaint();
    }

    public void setOnAisleClicked(Consumer<GridPos> onAisleClicked) {
        this.onAisleClicked = onAisleClicked;
    }

    private List<GridPos> computeBfsPath(WarehouseGrid g, GridPos start, GridPos goal) {
        if (start == null || goal == null || !g.isWalkable(start) || !g.isWalkable(goal)) {
            return List.of();
        }
        if (start.equals(goal)) return List.of(start);
        Map<GridPos, GridPos> parent = new HashMap<>();
        Deque<GridPos> q = new ArrayDeque<>();
        parent.put(start, start);
        q.offer(start);
        boolean found = false;
        while (!q.isEmpty()) {
            GridPos cur = q.poll();
            if (cur.equals(goal)) {
                found = true;
                break;
            }
            for (int[] d : DIRS) {
                GridPos nxt = new GridPos(cur.row() + d[0], cur.col() + d[1]);
                if (g.isWalkable(nxt) && !parent.containsKey(nxt)) {
                    parent.put(nxt, cur);
                    q.offer(nxt);
                }
            }
        }
        if (!found) return List.of();
        List<GridPos> path = new ArrayList<>();
        for (GridPos cur = goal; cur != null; cur = parent.get(cur)) {
            path.add(cur);
            if (cur.equals(start)) break;
        }
        Collections.reverse(path);
        return path;
    }

    @Override
    public String getToolTipText(MouseEvent e) {
        if (grid == null) return null;
        GridPos pos = pixelToGrid(e.getX(), e.getY());
        if (pos == null) return null;
        ShelfSlot slot = shelfByPos.get(pos);
        if (slot != null) {
            int used = slot.getMaxCapacity() - slot.getRemainingCapacity();
            String distStr = slot.getDistanceToDock() == Integer.MAX_VALUE ? "UNREACHABLE" : String.valueOf(slot.getDistanceToDock());
            return String.format("<html><b>%s</b> (Zone %d)<br>Dock Dist: %s<br>Used: %d / %d<br>Crates: %d</html>",
                    slot.getSlotId(), slot.getZoneId(), distStr, used, slot.getMaxCapacity(), slot.getStoredCrates().size());
        }
        if (pos.equals(grid.getDockPos())) {
            return "Dispatch / Receiving Dock (" + pos.row() + "," + pos.col() + ") | Pending queue: " + pendingQueueCount;
        }
        return "Tile (" + pos.row() + "," + pos.col() + ")";
    }

    private GridPos pixelToGrid(int px, int py) {
        int col = (px - OFFSET_X) / TILE;
        int row = (py - OFFSET_Y) / TILE;
        if (grid == null || row < 0 || col < 0 || row >= grid.getRows() || col >= grid.getCols()) {
            return null;
        }
        return new GridPos(row, col);
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        if (grid == null) {
            g2.setColor(ThemePalette.M1_TEAL);
            g2.setFont(new Font("SansSerif", Font.BOLD, 14));
            g2.drawString("[Tab 1 — Member 1] Click 'Load Standalone Sample' to watch live Cargo Sorting & Shelf Slotting", 24, 42);
            return;
        }

        for (int r = 0; r < grid.getRows(); r++) {
            for (int c = 0; c < grid.getCols(); c++) {
                int x = OFFSET_X + c * TILE;
                int y = OFFSET_Y + r * TILE;
                GridPos pos = new GridPos(r, c);

                if (grid.isWall(pos) || grid.isBlocked(pos)) {
                    g2.setColor(ThemePalette.SHELF_BLOCKED);
                    g2.fillRect(x, y, TILE, TILE);
                    if (!grid.isWall(pos)) {
                        g2.setColor(ThemePalette.ROAD_JAM);
                        g2.setStroke(new BasicStroke(2.0f));
                        g2.drawLine(x + 5, y + 5, x + TILE - 5, y + TILE - 5);
                        g2.drawLine(x + 5, y + TILE - 5, x + TILE - 5, y + 5);
                        g2.setStroke(new BasicStroke(1.0f));
                    }
                } else if (pos.equals(grid.getDockPos())) {
                    g2.setColor(new Color(0xBBF7D0));
                    g2.fillRect(x, y, TILE, TILE);
                    g2.setColor(new Color(0x15803D));
                    g2.setStroke(new BasicStroke(2.5f));
                    g2.drawRect(x + 1, y + 1, TILE - 2, TILE - 2);
                    g2.setStroke(new BasicStroke(1f));
                    g2.setFont(new Font("SansSerif", Font.BOLD, 8));
                    g2.drawString("DOCK", x + 2, y + 17);
                } else if (shelfByPos.containsKey(pos)) {
                    ShelfSlot slot = shelfByPos.get(pos);
                    g2.setColor(resolveShelfColor(slot));
                    g2.fillRect(x + 2, y + 2, TILE - 4, TILE - 4);
                    // Draw compact fill count inside occupied shelves
                    if (!slot.getStoredCrates().isEmpty()) {
                        g2.setColor(Color.WHITE);
                        g2.setFont(new Font("SansSerif", Font.BOLD, 9));
                        String cnt = String.valueOf(slot.getStoredCrates().size());
                        g2.drawString(cnt, x + TILE / 2 - 3, y + TILE / 2 + 4);
                    }
                } else {
                    g2.setColor(Color.WHITE);
                    g2.fillRect(x, y, TILE, TILE);
                }

                g2.setColor(ThemePalette.GRID_LINE);
                g2.drawRect(x, y, TILE, TILE);
            }
        }

        // Draw animated BFS slotting path from Dock -> Target Shelf access tile
        if (activeBfsPath.size() >= 2) {
            g2.setColor(ThemePalette.M2_AMBER);
            g2.setStroke(new BasicStroke(3.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                    10f, new float[]{6f, 4f}, 0f));
            for (int i = 0; i + 1 < activeBfsPath.size(); i++) {
                GridPos a = activeBfsPath.get(i);
                GridPos b = activeBfsPath.get(i + 1);
                int x1 = OFFSET_X + a.col() * TILE + TILE / 2;
                int y1 = OFFSET_Y + a.row() * TILE + TILE / 2;
                int x2 = OFFSET_X + b.col() * TILE + TILE / 2;
                int y2 = OFFSET_Y + b.row() * TILE + TILE / 2;
                g2.drawLine(x1, y1, x2, y2);
            }
            // Draw moving crate dot at the destination access tile
            GridPos end = activeBfsPath.get(activeBfsPath.size() - 1);
            int ex = OFFSET_X + end.col() * TILE + TILE / 2;
            int ey = OFFSET_Y + end.row() * TILE + TILE / 2;
            g2.setColor(new Color(0xF59E0B));
            g2.fillOval(ex - 6, ey - 6, 12, 12);
            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(1.5f));
            g2.drawOval(ex - 6, ey - 6, 12, 12);
        }

        // Highlight the shelf that just received a crate
        if (highlightedShelfPos != null) {
            int hx = OFFSET_X + highlightedShelfPos.col() * TILE;
            int hy = OFFSET_Y + highlightedShelfPos.row() * TILE;
            g2.setColor(new Color(0xF59E0B));
            g2.setStroke(new BasicStroke(3.0f));
            g2.drawRect(hx + 1, hy + 1, TILE - 2, TILE - 2);
            g2.setStroke(new BasicStroke(1.0f));
        }

        // Bottom live status + legend overlay
        int ly = OFFSET_Y + grid.getRows() * TILE + 18;
        g2.setFont(new Font("SansSerif", Font.BOLD, 12));
        g2.setColor(ThemePalette.NAVY);
        g2.drawString(lastPlacedBanner + "   |   Unload Queue: " + pendingQueueCount + " crate(s)", OFFSET_X, ly);

        g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
        g2.setColor(new Color(0x475569));
        String modeText = popularityMode ? "Heatmap: Popularity (Yellow->Red)" : "Heatmap: Fill Rate (Gray->Teal)";
        g2.drawString(modeText + "  |  Amber Trail = Live Slotting BFS Path  |  "
                + (blockAisleMode ? "CLICK AISLE TO BLOCK (ON)" : "Block mode OFF"), OFFSET_X, ly + 18);
    }

    private Color resolveShelfColor(ShelfSlot slot) {
        if (popularityMode) {
            if (slot.getStoredCrates().isEmpty()) return ThemePalette.SHELF_EMPTY;
            double avgPop = slot.getStoredCrates().stream().mapToInt(c -> c.popularityClass()).average().orElse(0.0);
            if (avgPop >= 4.0) return new Color(0xDC2626);
            if (avgPop >= 2.5) return new Color(0xF59E0B);
            return new Color(0xFEF3C7);
        } else {
            double ratio = slot.getMaxCapacity() > 0
                    ? (double) (slot.getMaxCapacity() - slot.getRemainingCapacity()) / slot.getMaxCapacity()
                    : 0.0;
            if (ratio >= 0.85) return ThemePalette.SHELF_FULL;
            if (ratio > 0.0) return ThemePalette.SHELF_MID;
            return ThemePalette.SHELF_EMPTY;
        }
    }
}
