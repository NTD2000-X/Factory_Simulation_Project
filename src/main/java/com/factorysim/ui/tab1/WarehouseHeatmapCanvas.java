package com.factorysim.ui.tab1;

import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.ShelfSlot;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.ui.ThemePalette;

import javax.swing.JPanel;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * [M1-3.2] Interactive 24x16 double-buffered warehouse heatmap canvas.
 * Supports fill-rate vs popularity heatmap modes, hover tooltips, and click-to-block-aisle.
 */
public class WarehouseHeatmapCanvas extends JPanel {
    private static final int TILE = 28;
    private static final int OFFSET_X = 24;
    private static final int OFFSET_Y = 24;

    private WarehouseGrid grid;
    private Map<GridPos, ShelfSlot> shelfByPos = new HashMap<>();
    private boolean popularityMode = false;
    private boolean blockAisleMode = false;
    private Consumer<GridPos> onAisleClicked;

    public WarehouseHeatmapCanvas() {
        setDoubleBuffered(true);
        setBackground(ThemePalette.CANVAS_BG);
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
        }
        repaint();
    }

    public void setPopularityMode(boolean popularityMode) {
        this.popularityMode = popularityMode;
        repaint();
    }

    public void setBlockAisleMode(boolean blockAisleMode) {
        this.blockAisleMode = blockAisleMode;
    }

    public void setOnAisleClicked(Consumer<GridPos> onAisleClicked) {
        this.onAisleClicked = onAisleClicked;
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
            return "Dispatch / Receiving Dock (" + pos.row() + "," + pos.col() + ")";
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
        if (grid == null) return;

        Graphics2D g2 = (Graphics2D) g;
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

        for (int r = 0; r < grid.getRows(); r++) {
            for (int c = 0; c < grid.getCols(); c++) {
                int x = OFFSET_X + c * TILE;
                int y = OFFSET_Y + r * TILE;
                GridPos pos = new GridPos(r, c);

                if (grid.isWall(pos) || grid.isBlocked(pos)) {
                    g2.setColor(ThemePalette.SHELF_BLOCKED);
                    g2.fillRect(x, y, TILE, TILE);
                } else if (pos.equals(grid.getDockPos())) {
                    g2.setColor(new Color(0xBBF7D0));
                    g2.fillRect(x, y, TILE, TILE);
                    g2.setColor(new Color(0x15803D));
                    g2.setStroke(new BasicStroke(2.5f));
                    g2.drawRect(x + 1, y + 1, TILE - 2, TILE - 2);
                    g2.setStroke(new BasicStroke(1f));
                } else if (shelfByPos.containsKey(pos)) {
                    ShelfSlot slot = shelfByPos.get(pos);
                    g2.setColor(resolveShelfColor(slot));
                    g2.fillRect(x + 2, y + 2, TILE - 4, TILE - 4);
                } else {
                    g2.setColor(Color.WHITE);
                    g2.fillRect(x, y, TILE, TILE);
                }

                g2.setColor(ThemePalette.GRID_LINE);
                g2.drawRect(x, y, TILE, TILE);
            }
        }

        // Bottom-left legend overlay
        int ly = OFFSET_Y + grid.getRows() * TILE + 12;
        g2.setFont(new Font("SansSerif", Font.PLAIN, 12));
        g2.setColor(new Color(0x334155));
        String modeText = popularityMode ? "Heatmap: Popularity (Yellow->Red)" : "Heatmap: Fill Rate (Gray->Teal)";
        g2.drawString(modeText + "  |  Hover any shelf to inspect  |  " + (blockAisleMode ? "CLICK AISLE TO BLOCK" : "Block mode OFF"),
                OFFSET_X, ly + 12);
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
