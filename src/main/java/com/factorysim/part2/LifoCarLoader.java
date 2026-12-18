package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Vehicle;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * [M2-3.1] LIFO Stack Car Loader:
 *  - Proposed: pushes parcels in REVERSE delivery stop order -> Stop #1 sits at rear door (0 rehandles)
 *  - Baseline: pushes parcels sorted by ascending Order ID (ignores route stop order) -> O(m^2) worst-case rehandles
 */
public class LifoCarLoader {
    public record LoadingComparison(
            int proposedRehandles,
            int baselineRehandles,
            int rehandlesSaved,
            List<Order> proposedTopToBottom,
            List<Order> baselineTopToBottom
    ) {}

    /** Proposed loader: pushes orderedDeliveries in reverse so index 0 is on top of cargoStack. */
    public void loadReverseStopOrder(Vehicle vehicle, List<Order> orderedDeliveries) {
        vehicle.getCargoStack().clear();
        if (orderedDeliveries == null) return;
        for (int i = orderedDeliveries.size() - 1; i >= 0; i--) {
            Order o = orderedDeliveries.get(i);
            o.setState(Order.OrderState.LOADED);
            vehicle.getCargoStack().push(o);
        }
    }

    /** Baseline loader: ignores city stop sequence and pushes orders by ascending Order ID. */
    public void loadByOrderIdBaseline(Vehicle vehicle, List<Order> orders) {
        vehicle.getCargoStack().clear();
        if (orders == null) return;
        List<Order> byId = new ArrayList<>(orders);
        byId.sort(Comparator.comparing(Order::getOrderId));
        for (Order o : byId) {
            o.setState(Order.OrderState.LOADED);
            vehicle.getCargoStack().push(o);
        }
    }

    /** Simulates unloading a vehicle stack along the delivery sequence and counts exact rehandles. */
    public int simulateUnloadRehandles(Deque<Order> initialStack, List<Order> deliveryOrder, StatsCounter stats) {
        if (initialStack == null || deliveryOrder == null) return 0;
        Deque<Order> stack = new ArrayDeque<>(initialStack);
        Deque<Order> curb = new ArrayDeque<>();
        int rehandles = 0;

        for (Order target : deliveryOrder) {
            while (!stack.isEmpty() && !stack.peek().getOrderId().equals(target.getOrderId())) {
                curb.push(stack.pop());
                rehandles++;
            }
            if (!stack.isEmpty()) {
                stack.pop(); // deliver target at customer stop
            }
            while (!curb.isEmpty()) {
                stack.push(curb.pop());
                rehandles++;
            }
        }
        if (stats != null) {
            stats.rehandles += rehandles;
        }
        return rehandles;
    }

    /** Compares Proposed LIFO reverse loading vs. Order-ID baseline on identical delivery sequence. */
    public LoadingComparison compareProposedVsBaseline(List<Order> orderedDeliveries, StatsCounter stats) {
        if (orderedDeliveries == null || orderedDeliveries.isEmpty()) {
            return new LoadingComparison(0, 0, 0, List.of(), List.of());
        }

        Deque<Order> proposedStack = new ArrayDeque<>();
        for (int i = orderedDeliveries.size() - 1; i >= 0; i--) {
            proposedStack.push(orderedDeliveries.get(i));
        }
        int proposedRehandles = simulateUnloadRehandles(proposedStack, orderedDeliveries, stats);

        Deque<Order> baselineStack = new ArrayDeque<>();
        List<Order> byId = new ArrayList<>(orderedDeliveries);
        byId.sort(Comparator.comparing(Order::getOrderId));
        for (Order o : byId) {
            baselineStack.push(o);
        }
        int baselineRehandles = simulateUnloadRehandles(baselineStack, orderedDeliveries, null);

        return new LoadingComparison(
                proposedRehandles,
                baselineRehandles,
                Math.max(0, baselineRehandles - proposedRehandles),
                List.copyOf(proposedStack),
                List.copyOf(baselineStack)
        );
    }
}
