package com.factorysim.core.model;

public class CityEdge {
    private final int id;
    private final int from;
    private final int to;
    private final double lengthMeters;
    private final double maxSpeedMps;
    private final int roadClass;
    private boolean closed = false;

    public CityEdge(int id, int from, int to, double lengthMeters, double maxSpeedMps, int roadClass) {
        this.id = id;
        this.from = from;
        this.to = to;
        this.lengthMeters = lengthMeters;
        this.maxSpeedMps = maxSpeedMps;
        this.roadClass = roadClass;
    }

    public int getId() { return id; }
    public int getFrom() { return from; }
    public int getTo() { return to; }
    public double getLengthMeters() { return lengthMeters; }
    public double getMaxSpeedMps() { return maxSpeedMps; }
    public int getRoadClass() { return roadClass; }
    public boolean isClosed() { return closed; }
    public void setClosed(boolean closed) { this.closed = closed; }

    public int baseTravelTicks() {
        return Math.max(1, (int) Math.ceil(lengthMeters / maxSpeedMps));
    }
}
