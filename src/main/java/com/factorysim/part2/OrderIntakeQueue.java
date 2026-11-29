package com.factorysim.part2;

import com.factorysim.core.model.Order;

import java.util.Comparator;
import java.util.PriorityQueue;

/** [M2-1.2] Min-Heap priority queue ordered by (deadlineTick ASC, arrivalTick ASC). */
public class OrderIntakeQueue {
    private final PriorityQueue<Order> queue = new PriorityQueue<>(
            Comparator.comparingInt(Order::getDeadlineTick)
                    .thenComparingInt(Order::getArrivalTick)
    );

    public void enqueue(Order order) { queue.offer(order); }
    public Order pollNext() { return queue.poll(); }
    public boolean isEmpty() { return queue.isEmpty(); }
    public int size() { return queue.size(); }
}
