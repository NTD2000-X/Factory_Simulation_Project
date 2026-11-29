package com.factorysim.core.model;

import java.util.ArrayList;
import java.util.List;

public class Picker {
    private final String pickerId;
    private GridPos currentPos;
    private final int carryCap;
    private int currentLoad = 0;
    private int totalWalkSteps = 0;
    private final List<StockAllocation> remainingStops = new ArrayList<>();
    private final List<StockAllocation> completedPicks = new ArrayList<>();

    public Picker(String pickerId, GridPos startPos, int carryCap) {
        this.pickerId = pickerId;
        this.currentPos = startPos;
        this.carryCap = carryCap;
    }

    public String getPickerId() { return pickerId; }
    public GridPos getCurrentPos() { return currentPos; }
    public void setCurrentPos(GridPos pos) { this.currentPos = pos; }
    public int getCarryCap() { return carryCap; }
    public int getCurrentLoad() { return currentLoad; }
    public void setCurrentLoad(int load) { this.currentLoad = load; }
    public int getTotalWalkSteps() { return totalWalkSteps; }
    public void incrementWalkSteps(int steps) { this.totalWalkSteps += steps; }
    public List<StockAllocation> getRemainingStops() { return remainingStops; }
    public List<StockAllocation> getCompletedPicks() { return completedPicks; }
}
