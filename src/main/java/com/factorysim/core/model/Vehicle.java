package com.factorysim.core.model;

import java.util.ArrayDeque;
import java.util.Deque;

public class Vehicle {
    public enum VehicleState { IDLE_AT_DEPOT, LOADING, EN_ROUTE, RETURNING }

    private final String carId;
    private final int weightCap;
    private final int volumeCap;
    private int currentNode;
    private int nextNode;
    private int etaNextNode;
    private VehicleState state = VehicleState.IDLE_AT_DEPOT;
    private final Deque<Order> cargoStack = new ArrayDeque<>();

    public Vehicle(String carId, int weightCap, int volumeCap, int depotNodeId) {
        this.carId = carId;
        this.weightCap = weightCap;
        this.volumeCap = volumeCap;
        this.currentNode = depotNodeId;
        this.nextNode = depotNodeId;
        this.etaNextNode = 0;
    }

    public String getCarId() { return carId; }
    public int getWeightCap() { return weightCap; }
    public int getVolumeCap() { return volumeCap; }
    public int getCurrentNode() { return currentNode; }
    public void setCurrentNode(int node) { this.currentNode = node; }
    public int getNextNode() { return nextNode; }
    public void setNextNode(int node) { this.nextNode = node; }
    public int getEtaNextNode() { return etaNextNode; }
    public void setEtaNextNode(int tick) { this.etaNextNode = tick; }
    public VehicleState getState() { return state; }
    public void setState(VehicleState state) { this.state = state; }
    public Deque<Order> getCargoStack() { return cargoStack; }
}
