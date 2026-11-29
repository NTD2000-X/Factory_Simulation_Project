package com.factorysim.core.model;

public record GridPos(int row, int col) {
    public int manhattanTo(GridPos other) {
        return Math.abs(this.row - other.row) + Math.abs(this.col - other.col);
    }
}
