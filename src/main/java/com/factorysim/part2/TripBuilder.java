package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.CityNode;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Trip;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part3.CityGraph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * [M2-2.3] Trip Building:
 *  1. Angular Sweep geographic clustering (sort customer coordinates by polar angle around depot)
 *  2. 0/1 Knapsack Dynamic Programming O(n * C) maximizing priority value within car weightCap
 *  3. Greedy value-per-weight baseline for direct experimental comparison
 */
public class TripBuilder {
    public record TripBuildResult(
            List<Trip> trips,
            List<Order> deferredOrders,
            double totalPriorityValue,
            int totalWeightLoaded
    ) {}

    private int nextTripSeq = 1;

    /**
     * Exact 0/1 Knapsack Dynamic Programming in O(n * C) time and O(n * C) space.
     * Guaranteed to achieve priority value >= Greedy value/weight on 100% of inputs.
     */
    public List<Order> selectOrdersKnapsackDp(List<Order> candidates, int carCapacity, StatsCounter stats) {
        if (candidates == null || candidates.isEmpty() || carCapacity <= 0) {
            return Collections.emptyList();
        }

        int n = candidates.size();
        double[][] dp = new double[n + 1][carCapacity + 1];

        for (int i = 1; i <= n; i++) {
            Order o = candidates.get(i - 1);
            int w = o.getTotalWeight();
            double v = o.getPriorityValue();
            for (int c = 0; c <= carCapacity; c++) {
                if (stats != null) stats.dpStates++;
                dp[i][c] = dp[i - 1][c];
                if (w > 0 && w <= c && dp[i - 1][c - w] + v > dp[i][c] + 1e-9) {
                    dp[i][c] = dp[i - 1][c - w] + v;
                }
            }
        }

        List<Order> selected = new ArrayList<>();
        int c = carCapacity;
        for (int i = n; i >= 1; i--) {
            if (dp[i][c] > dp[i - 1][c] + 1e-9) {
                Order o = candidates.get(i - 1);
                selected.add(o);
                c -= o.getTotalWeight();
            }
        }
        Collections.reverse(selected);
        return selected;
    }

    /** Greedy baseline sorting orders by descending (priorityValue / totalWeight). */
    public List<Order> selectOrdersGreedyBaseline(List<Order> candidates, int carCapacity) {
        if (candidates == null || candidates.isEmpty() || carCapacity <= 0) {
            return Collections.emptyList();
        }
        List<Order> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator
                .comparingDouble((Order o) -> o.getPriorityValue() / Math.max(1, o.getTotalWeight()))
                .reversed()
                .thenComparing(Order::getOrderId));

        List<Order> selected = new ArrayList<>();
        int used = 0;
        for (Order o : sorted) {
            int w = o.getTotalWeight();
            if (w > 0 && used + w <= carCapacity) {
                selected.add(o);
                used += w;
            }
        }
        return selected;
    }

    /** Computes normalized polar angle from 0 inclusive to 2*PI exclusive around the city depot. */
    public double polarAngleFromDepot(Order order, CityGraph cityGraph) {
        if (cityGraph == null) return 0.0;
        CityNode depot = cityGraph.getNode(cityGraph.getDepotNodeId());
        CityNode dest = cityGraph.getNode(order.getDestNodeId());
        if (depot == null || dest == null) return 0.0;
        double theta = Math.atan2(dest.y() - depot.y(), dest.x() - depot.x());
        return (theta < 0.0) ? (theta + 2.0 * Math.PI) : theta;
    }

    private double squaredDistFromDepot(Order order, CityGraph cityGraph) {
        if (cityGraph == null) return 0.0;
        CityNode depot = cityGraph.getNode(cityGraph.getDepotNodeId());
        CityNode dest = cityGraph.getNode(order.getDestNodeId());
        if (depot == null || dest == null) return 0.0;
        double dx = dest.x() - depot.x();
        double dy = dest.y() - depot.y();
        return dx * dx + dy * dy;
    }

    /** Sorts orders counter-clockwise around the factory depot by polar angle in O(n log n). */
    public List<Order> sortByPolarAngle(List<Order> orders, CityGraph cityGraph) {
        if (orders == null || orders.isEmpty()) {
            return Collections.emptyList();
        }
        List<Order> sorted = new ArrayList<>(orders);
        if (cityGraph == null) {
            sorted.sort(Comparator.comparing(Order::getOrderId));
            return sorted;
        }
        sorted.sort(Comparator
                .comparingDouble((Order o) -> polarAngleFromDepot(o, cityGraph))
                .thenComparingDouble(o -> squaredDistFromDepot(o, cityGraph))
                .thenComparing(Order::getOrderId));
        return sorted;
    }

    /**
     * Partitions ready orders into up to vehicleCount geographically compact angular
     * wedges around the depot using an Angular Sweep.
     */
    public List<List<Order>> clusterByAngularSweep(List<Order> orders, CityGraph cityGraph, int vehicleCount) {
        if (orders == null || orders.isEmpty() || vehicleCount <= 0) {
            return Collections.emptyList();
        }
        List<Order> swept = sortByPolarAngle(orders, cityGraph);
        int sectorCount = Math.min(vehicleCount, swept.size());

        int totalWeight = swept.stream().mapToInt(Order::getTotalWeight).sum();
        double targetSectorWeight = Math.max(1.0, (double) totalWeight / sectorCount);

        List<List<Order>> sectors = new ArrayList<>(sectorCount);
        List<Order> currentSector = new ArrayList<>();
        int currentWeight = 0;

        for (int i = 0; i < swept.size(); i++) {
            Order o = swept.get(i);
            int remainingOrders = swept.size() - i;
            int remainingSectors = sectorCount - sectors.size();

            if (!currentSector.isEmpty()
                    && remainingSectors > 1
                    && remainingOrders >= remainingSectors
                    && currentWeight >= targetSectorWeight) {
                sectors.add(currentSector);
                currentSector = new ArrayList<>();
                currentWeight = 0;
            }
            currentSector.add(o);
            currentWeight += o.getTotalWeight();
        }
        if (!currentSector.isEmpty()) {
            sectors.add(currentSector);
        }
        return sectors;
    }

    /**
     * Builds fleet trips across multiple vehicles:
     *   1. Clusters ready orders into angular wedges via Angular Sweep (if cityGraph provided)
     *   2. Selects optimal value subset per vehicle via 0/1 Knapsack DP (or Greedy baseline)
     *   3. Rolls any unplaced orders forward to spare fleet capacity, explicitly reporting deferred orders
     */
    public TripBuildResult buildFleetTrips(List<Order> readyOrders, List<Vehicle> availableCars,
                                           CityGraph cityGraph, boolean useKnapsackDp,
                                           int dispatchTick, StatsCounter stats) {
        if (readyOrders == null || readyOrders.isEmpty() || availableCars == null || availableCars.isEmpty()) {
            return new TripBuildResult(List.of(), readyOrders == null ? List.of() : List.copyOf(readyOrders), 0.0, 0);
        }

        List<List<Order>> sectors = (cityGraph != null && availableCars.size() > 1)
                ? clusterByAngularSweep(readyOrders, cityGraph, availableCars.size())
                : List.of(sortByPolarAngle(readyOrders, cityGraph));

        List<Trip> trips = new ArrayList<>();
        List<Order> carryover = new ArrayList<>();
        double grandValue = 0.0;
        int grandWeight = 0;

        for (int carIdx = 0; carIdx < availableCars.size(); carIdx++) {
            Vehicle car = availableCars.get(carIdx);
            List<Order> pool = new ArrayList<>(carryover);
            carryover.clear();
            if (carIdx < sectors.size()) {
                pool.addAll(sectors.get(carIdx));
            }
            if (carIdx == availableCars.size() - 1) {
                for (int s = carIdx + 1; s < sectors.size(); s++) {
                    pool.addAll(sectors.get(s));
                }
            }
            if (pool.isEmpty()) continue;

            List<Order> chosen = useKnapsackDp
                    ? selectOrdersKnapsackDp(pool, car.getWeightCap(), stats)
                    : selectOrdersGreedyBaseline(pool, car.getWeightCap());

            if (!chosen.isEmpty()) {
                double val = chosen.stream().mapToDouble(Order::getPriorityValue).sum();
                int wt = chosen.stream().mapToInt(Order::getTotalWeight).sum();
                trips.add(new Trip("TRIP-" + (nextTripSeq++), car, List.copyOf(chosen), dispatchTick, val, wt));
                grandValue += val;
                grandWeight += wt;
                pool.removeAll(chosen);
            }
            carryover.addAll(pool);
        }

        return new TripBuildResult(
                Collections.unmodifiableList(trips),
                Collections.unmodifiableList(carryover),
                grandValue,
                grandWeight
        );
    }
}
