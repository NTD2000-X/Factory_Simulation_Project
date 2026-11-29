package com.factorysim.core.model;

import java.util.List;

public class Order {
    public enum OrderState {
        QUEUED, RESERVED, BACKORDERED, PICKING, READY_FOR_DISPATCH, LOADED, DELIVERED, LATE, REJECTED
    }

    private final String orderId;
    private final int arrivalTick;
    private final int deadlineTick;
    private final int destNodeId;
    private final double priorityValue;
    private final int totalWeight;
    private final int totalVolume;
    private final List<OrderLine> lines;
    private OrderState state = OrderState.QUEUED;
    private String statusReason = "";

    public Order(String orderId, int arrivalTick, int deadlineTick, int destNodeId,
                 double priorityValue, int totalWeight, int totalVolume, List<OrderLine> lines) {
        this.orderId = orderId;
        this.arrivalTick = arrivalTick;
        this.deadlineTick = deadlineTick;
        this.destNodeId = destNodeId;
        this.priorityValue = priorityValue;
        this.totalWeight = totalWeight;
        this.totalVolume = totalVolume;
        this.lines = List.copyOf(lines);
    }

    public String getOrderId() { return orderId; }
    public int getArrivalTick() { return arrivalTick; }
    public int getDeadlineTick() { return deadlineTick; }
    public int getDestNodeId() { return destNodeId; }
    public double getPriorityValue() { return priorityValue; }
    public int getTotalWeight() { return totalWeight; }
    public int getTotalVolume() { return totalVolume; }
    public List<OrderLine> getLines() { return lines; }
    public OrderState getState() { return state; }
    public void setState(OrderState state) { this.state = state; }
    public String getStatusReason() { return statusReason; }
    public void setStatusReason(String statusReason) { this.statusReason = statusReason; }
}
