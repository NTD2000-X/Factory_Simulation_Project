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
 * [M2-2.3 / M2-4.2] Trip Building:
 *  1. Angular Sweep geographic clustering (polar angle sort around depot)
 *  2. 1D 0/1 Knapsack DP O(n * W) maximizing priority value within car weightCap
 *  3. [M2-4.2 Extension] 2D Dual-Capacity Knapsack DP O(n * W * V) respecting BOTH weightCap and volumeCap
 *  4. Greedy baselines (1D & 2D) for experimental comparison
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
     * Exact 1D 0/1 Knapsack Dynamic Programming in O(n * C) time and O(n * C) space.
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

    /**
     * [M2-4.2] Exact 2D Dual-Capacity 0/1 Knapsack DP in O(n * W * V) time:
     * Maximizes total priorityValue subject to sum(totalWeight) <= weightCap AND sum(totalVolume) <= volumeCap.
     */
    public List<Order> selectOrdersDualCapacityKnapsackDp(List<Order> candidates,
                                                          int weightCap, int volumeCap,
                                                          StatsCounter stats) {
        if (candidates == null || candidates.isEmpty() || weightCap <= 0 || volumeCap <= 0) {
            return Collections.emptyList();
        }

        int n = candidates.size();
        double[][] dp = new double[weightCap + 1][volumeCap + 1];
        boolean[][][] take = new boolean[n][weightCap + 1][volumeCap + 1];

        for (int i = 0; i < n; i++) {
            Order o = candidates.get(i);
            int wt = o.getTotalWeight();
            int vol = o.getTotalVolume();
            double val = o.getPriorityValue();
            if (wt <= 0 || vol <= 0 || wt > weightCap || vol > volumeCap) {
                continue;
            }
            for (int cw = weightCap; cw >= wt; cw--) {
                for (int cv = volumeCap; cv >= vol; cv--) {
                    if (stats != null) stats.dpStates++;
                    double cand = dp[cw - wt][cv - vol] + val;
                    if (cand > dp[cw][cv] + 1e-9) {
                        dp[cw][cv] = cand;
                        take[i][cw][cv] = true;
                    }
                }
            }
        }

        List<Order> selected = new ArrayList<>();
        int cw = weightCap;
        int cv = volumeCap;
        for (int i = n - 1; i >= 0; i--) {
            if (take[i][cw][cv]) {
                Order o = candidates.get(i);
                selected.add(o);
                cw -= o.getTotalWeight();
                cv -= o.getTotalVolume();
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

    /** Dual-capacity Greedy baseline sorting by descending priorityValue / (weight/W + volume/V). */
    public List<Order> selectOrdersDualCapacityGreedyBaseline(List<Order> candidates, int weightCap, int volumeCap) {
        if (candidates == null || candidates.isEmpty() || weightCap <= 0 || volumeCap <= 0) {
            return Collections.emptyList();
        }
        List<Order> sorted = new ArrayList<>(candidates);
        sorted.sort(Comparator
                .comparingDouble((Order o) -> {
                    double normCost = ((double) o.getTotalWeight() / weightCap) + ((double) o.getTotalVolume() / volumeCap);
                    return o.getPriorityValue() / Math.max(1e-6, normCost);
                })
                .reversed()
                .thenComparing(Order::getOrderId));

        List<Order> selected = new ArrayList<>();
        int usedW = 0;
        int usedV = 0;
        for (Order o : sorted) {
            int w = o.getTotalWeight();
            int v = o.getTotalVolume();
            if (w > 0 && v > 0 && usedW + w <= weightCap && usedV + v <= volumeCap) {
                selected.add(o);
                usedW += w;
                usedV += v;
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

    /** Partitions ready orders into up to vehicleCount compact angular wedges around the depot. */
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

    /** Builds fleet trips using 1D weight-capacity Knapsack DP (or Greedy baseline). */
    public TripBuildResult buildFleetTrips(List<Order> readyOrders, List<Vehicle> availableCars,
                                           CityGraph cityGraph, boolean useKnapsackDp,
                                           int dispatchTick, StatsCounter stats) {
        return buildFleetTripsInternal(readyOrders, availableCars, cityGraph, useKnapsackDp, false, dispatchTick, stats);
    }

    /** [M2-4.2] Builds fleet trips enforcing BOTH weightCap and volumeCap via 2D Knapsack DP (or 2D Greedy). */
    public TripBuildResult buildFleetTripsDualCapacity(List<Order> readyOrders, List<Vehicle> availableCars,
                                                       CityGraph cityGraph, boolean useKnapsackDp,
                                                       int dispatchTick, StatsCounter stats) {
        return buildFleetTripsInternal(readyOrders, availableCars, cityGraph, useKnapsackDp, true, dispatchTick, stats);
    }

    private TripBuildResult buildFleetTripsInternal(List<Order> readyOrders, List<Vehicle> availableCars,
                                                    CityGraph cityGraph, boolean useKnapsackDp,
                                                    boolean enforceDualVolumeCap,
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

            List<Order> chosen;
            if (enforceDualVolumeCap) {
                chosen = useKnapsackDp
                        ? selectOrdersDualCapacityKnapsackDp(pool, car.getWeightCap(), car.getVolumeCap(), stats)
                        : selectOrdersDualCapacityGreedyBaseline(pool, car.getWeightCap(), car.getVolumeCap());
            } else {
                chosen = useKnapsackDp
                        ? selectOrdersKnapsackDp(pool, car.getWeightCap(), stats)
                        : selectOrdersGreedyBaseline(pool, car.getWeightCap());
            }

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
