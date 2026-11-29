package com.factorysim.core.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public class ShelfSlot {
    private final String slotId;
    private final GridPos pos;
    private final GridPos accessTile;
    private final int zoneId;
    private final int maxCapacity;
    private int remainingCapacity;
    private int distanceToDock;
    private final List<Crate> storedCrates = new ArrayList<>();

    public ShelfSlot(String slotId, GridPos pos, GridPos accessTile, int zoneId, int maxCapacity) {
        this.slotId = slotId;
        this.pos = pos;
        this.accessTile = accessTile;
        this.zoneId = zoneId;
        this.maxCapacity = maxCapacity;
        this.remainingCapacity = maxCapacity;
        this.distanceToDock = Integer.MAX_VALUE;
    }

    public String getSlotId() { return slotId; }
    public GridPos getPos() { return pos; }
    public GridPos getAccessTile() { return accessTile; }
    public int getZoneId() { return zoneId; }
    public int getMaxCapacity() { return maxCapacity; }
    public int getRemainingCapacity() { return remainingCapacity; }
    public int getDistanceToDock() { return distanceToDock; }
    public void setDistanceToDock(int dist) { this.distanceToDock = dist; }

    public boolean canFit(Crate crate) {
        return crate.zoneId() == zoneId && crate.size() <= remainingCapacity;
    }

    public boolean place(Crate crate) {
        if (!canFit(crate)) {
            return false;
        }
        storedCrates.add(crate);
        remainingCapacity -= crate.size();
        return true;
    }

    public boolean removeCrate(String crateId) {
        for (int i = 0; i < storedCrates.size(); i++) {
            Crate c = storedCrates.get(i);
            if (c.crateId().equals(crateId)) {
                storedCrates.remove(i);
                remainingCapacity += c.size();
                return true;
            }
        }
        return false;
    }

    public List<Crate> getStoredCrates() {
        return Collections.unmodifiableList(storedCrates);
    }

    public double utilizationRatio() {
        return maxCapacity == 0 ? 0.0 : (double) (maxCapacity - remainingCapacity) / maxCapacity;
    }
}
