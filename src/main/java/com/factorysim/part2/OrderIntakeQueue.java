package com.factorysim.part2;

import com.factorysim.core.contracts.InboundEngine;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.StockAllocation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * [M2-1.2] Min-Heap order intake queue ordered deterministically by
 * (deadlineTick ASC, arrivalTick ASC, orderId ASC) with atomic two-phase stock
 * reservation and explicit BackorderQueue routing (0 partial locks on shortage).
 */
public class OrderIntakeQueue {
    public record ReservationOutcome(
            Order order,
            Order.OrderState resultingState,
            List<StockAllocation> allocations,
            String reason
    ) {}

    public static final Comparator<Order> PRIORITY_ORDER = Comparator
            .comparingInt(Order::getDeadlineTick)
            .thenComparingInt(Order::getArrivalTick)
            .thenComparing(Order::getOrderId);

    private final PriorityQueue<Order> queue = new PriorityQueue<>(PRIORITY_ORDER);
    private final Deque<Order> backorderQueue = new ArrayDeque<>();
    private final List<Order> reservedOrders = new ArrayList<>();
    private final Map<String, List<StockAllocation>> reservedAllocations = new HashMap<>();

    public void enqueue(Order order) {
        order.setState(Order.OrderState.QUEUED);
        order.setStatusReason("");
        queue.offer(order);
    }

    public Order peekNext() {
        return queue.peek();
    }

    public Order pollNext() {
        return queue.poll();
    }

    public boolean isEmpty() {
        return queue.isEmpty();
    }

    public int size() {
        return queue.size();
    }

    /**
     * Pops the highest-priority order and attempts atomic two-phase stock reservation.
     * Returns null if the intake queue is empty.
     */
    public ReservationOutcome processNextOrder(InboundEngine inbound, GridPos dockPos) {
        Order next = queue.poll();
        if (next == null) {
            return null;
        }
        return tryReserveAtomically(next, inbound, dockPos);
    }

    /** Drains all currently queued orders in priority order through atomic reservation. */
    public List<ReservationOutcome> processAllPending(InboundEngine inbound, GridPos dockPos) {
        List<ReservationOutcome> outcomes = new ArrayList<>();
        while (!queue.isEmpty()) {
            outcomes.add(processNextOrder(inbound, dockPos));
        }
        return outcomes;
    }

    /**
     * Two-phase atomic reservation:
     *   Phase 1: Aggregate required qty per SKU and verify ALL lines can be satisfied.
     *            If ANY SKU is short, reserve NOTHING (0 partial locks) and route to BackorderQueue.
     *   Phase 2: Commit all allocations in a single reserveStock() call.
     */
    public ReservationOutcome tryReserveAtomically(Order order, InboundEngine inbound, GridPos dockPos) {
        if (order.getLines() == null || order.getLines().isEmpty()) {
            order.setState(Order.OrderState.REJECTED);
            order.setStatusReason("EMPTY_ORDER");
            return new ReservationOutcome(order, Order.OrderState.REJECTED, List.of(), "EMPTY_ORDER");
        }

        // Aggregate required quantities per SKU (prevents double-claiming crates if a SKU repeats in lines)
        Map<String, Integer> requiredBySku = new LinkedHashMap<>();
        for (OrderLine line : order.getLines()) {
            if (line.qty() <= 0) {
                order.setState(Order.OrderState.REJECTED);
                order.setStatusReason("INVALID_QTY:" + line.sku());
                return new ReservationOutcome(order, Order.OrderState.REJECTED, List.of(), order.getStatusReason());
            }
            requiredBySku.merge(line.sku(), line.qty(), Integer::sum);
        }

        // Phase 1: Check ALL SKUs before locking a single crate
        List<StockAllocation> candidateAllocations = new ArrayList<>();
        Set<String> seenCrateIds = new HashSet<>();
        for (Map.Entry<String, Integer> entry : requiredBySku.entrySet()) {
            String sku = entry.getKey();
            int neededQty = entry.getValue();
            List<StockAllocation> found = inbound.findStock(sku, neededQty, dockPos);
            int totalFoundQty = 0;
            for (StockAllocation alloc : found) {
                if (seenCrateIds.add(alloc.crateId())) {
                    totalFoundQty += alloc.qty();
                }
            }
            if (totalFoundQty < neededQty) {
                String reason = "SHORTAGE:" + sku;
                order.setState(Order.OrderState.BACKORDERED);
                order.setStatusReason(reason);
                backorderQueue.offer(order);
                return new ReservationOutcome(order, Order.OrderState.BACKORDERED, List.of(), reason);
            }
            candidateAllocations.addAll(found);
        }

        // Phase 2: Atomic commit
        boolean committed = inbound.reserveStock(order.getOrderId(), candidateAllocations);
        if (!committed) {
            inbound.releaseReservation(order.getOrderId());
            String reason = "RESERVATION_CONFLICT";
            order.setState(Order.OrderState.BACKORDERED);
            order.setStatusReason(reason);
            backorderQueue.offer(order);
            return new ReservationOutcome(order, Order.OrderState.BACKORDERED, List.of(), reason);
        }

        List<StockAllocation> immutableAllocs = List.copyOf(candidateAllocations);
        order.setState(Order.OrderState.RESERVED);
        order.setStatusReason("");
        reservedOrders.add(order);
        reservedAllocations.put(order.getOrderId(), immutableAllocs);
        return new ReservationOutcome(order, Order.OrderState.RESERVED, immutableAllocs, "");
    }

    /**
     * Re-evaluates every currently backordered order (in deadline priority order)
     * after new cargo has arrived. Still-short orders remain in the BackorderQueue.
     */
    public List<ReservationOutcome> retryBackorders(InboundEngine inbound, GridPos dockPos) {
        if (backorderQueue.isEmpty()) {
            return Collections.emptyList();
        }
        List<Order> snapshot = new ArrayList<>(backorderQueue);
        backorderQueue.clear();
        snapshot.sort(PRIORITY_ORDER);

        List<ReservationOutcome> outcomes = new ArrayList<>(snapshot.size());
        for (Order o : snapshot) {
            outcomes.add(tryReserveAtomically(o, inbound, dockPos));
        }
        return outcomes;
    }

    public List<Order> getBackorderQueue() {
        return List.copyOf(backorderQueue);
    }

    public int backorderCount() {
        return backorderQueue.size();
    }

    public List<Order> getReservedOrders() {
        return Collections.unmodifiableList(reservedOrders);
    }

    public int reservedCount() {
        return reservedOrders.size();
    }

    public List<StockAllocation> getReservedAllocations(String orderId) {
        return reservedAllocations.getOrDefault(orderId, Collections.emptyList());
    }
}
