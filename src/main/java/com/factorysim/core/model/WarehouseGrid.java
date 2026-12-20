package com.factorysim.core.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class WarehouseGrid {
    private final int rows;
    private final int cols;
    private final GridPos dockPos;
    private final Set<GridPos> wallCells = new HashSet<>();
    private final Set<GridPos> blockedCells = new HashSet<>();
    private final Set<GridPos> shelfCells = new HashSet<>();
    private final List<ShelfSlot> shelves = new ArrayList<>();

    public WarehouseGrid(int rows, int cols, GridPos dockPos, Set<GridPos> walls, List<ShelfSlot> shelves) {
        this.rows = rows;
        this.cols = cols;
        this.dockPos = dockPos;
        this.wallCells.addAll(walls);
        this.blockedCells.addAll(walls);
        this.shelves.addAll(shelves);
        for (ShelfSlot s : shelves) {
            this.shelfCells.add(s.getPos());
        }
    }

    public int getRows() { return rows; }
    public int getCols() { return cols; }
    public GridPos getDockPos() { return dockPos; }
    public List<ShelfSlot> getShelves() { return shelves; }
    public Set<GridPos> getBlockedCells() { return blockedCells; }

    public boolean inBounds(GridPos p) {
        return p != null && p.row() >= 0 && p.row() < rows && p.col() >= 0 && p.col() < cols;
    }

    public boolean isInside(GridPos p) {
        return inBounds(p);
    }

    public boolean isWall(GridPos p) {
        return wallCells.contains(p);
    }

    public boolean isBlocked(GridPos p) {
        return blockedCells.contains(p);
    }

    public boolean isWalkable(GridPos p) {
        return inBounds(p) && !blockedCells.contains(p) && !shelfCells.contains(p);
    }

    public void blockAisle(GridPos cell) {
        if (inBounds(cell) && !cell.equals(dockPos)) {
            blockedCells.add(cell);
        }
    }

    public void unblockAisle(GridPos cell) {
        if (!wallCells.contains(cell)) {
            blockedCells.remove(cell);
        }
    }
}
