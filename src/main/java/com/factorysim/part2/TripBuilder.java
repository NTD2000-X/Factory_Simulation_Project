package com.factorysim.part2;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;

import java.util.ArrayList;
import java.util.List;

/** [M2-2.3] Angular Sweep geographic clustering + 0/1 Knapsack DP O(n*C) vs. Greedy value/weight baseline. */
public class TripBuilder {
    public List<Order> selectOrdersKnapsackDp(List<Order> candidates, int carCapacity, StatsCounter stats) {
        int n = candidates.size();
        double[][] dp = new double[n + 1][carCapacity + 1];

        for (int i = 1; i <= n; i++) {
            Order o = candidates.get(i - 1);
            int w = o.getTotalWeight();
            double v = o.getPriorityValue();
            for (int c = 0; c <= carCapacity; c++) {
                stats.dpStates++;
                dp[i][c] = dp[i - 1][c];
                if (w <= c && dp[i - 1][c - w] + v > dp[i][c]) {
                    dp[i][c] = dp[i - 1][c - w] + v;
                }
            }
        }

        List<Order> selected = new ArrayList<>();
        int c = carCapacity;
        for (int i = n; i >= 1; i--) {
            if (dp[i][c] > dp[i - 1][c]) {
                Order o = candidates.get(i - 1);
                selected.add(o);
                c -= o.getTotalWeight();
            }
        }
        return selected;
    }

    public List<Order> selectOrdersGreedyBaseline(List<Order> candidates, int carCapacity) {
        List<Order> sorted = new ArrayList<>(candidates);
        sorted.sort((a, b) -> Double.compare(
                b.getPriorityValue() / Math.max(1, b.getTotalWeight()),
                a.getPriorityValue() / Math.max(1, a.getTotalWeight())
        ));
        List<Order> selected = new ArrayList<>();
        int used = 0;
        for (Order o : sorted) {
            if (used + o.getTotalWeight() <= carCapacity) {
                selected.add(o);
                used += o.getTotalWeight();
            }
        }
        return selected;
    }
}
