package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/** [M2-3.1] LIFO Stack Car Loader: pushes reverse delivery order -> 0 unloading rehandles. */
public class LifoCarLoader {
    public void loadReverseStopOrder(Vehicle vehicle, List<Order> orderedDeliveries) {
        vehicle.getCargoStack().clear();
        for (int i = orderedDeliveries.size() - 1; i >= 0; i--) {
            vehicle.getCargoStack().push(orderedDeliveries.get(i));
        }
    }

    /** Simulates unloading a vehicle stack along the delivery sequence and counts exact rehandles. */
    public int simulateUnloadRehandles(Deque<Order> initialStack, List<Order> deliveryOrder, StatsCounter stats) {
        Deque<Order> stack = new ArrayDeque<>(initialStack);
        Deque<Order> curb = new ArrayDeque<>();
        int rehandles = 0;

        for (Order target : deliveryOrder) {
            while (!stack.isEmpty() && !stack.peek().getOrderId().equals(target.getOrderId())) {
                curb.push(stack.pop());
                rehandles++;
            }
            if (!stack.isEmpty()) {
                stack.pop(); // deliver target
            }
            while (!curb.isEmpty()) {
                stack.push(curb.pop());
                rehandles++;
            }
        }
        stats.rehandles += rehandles;
        return rehandles;
    }
}
