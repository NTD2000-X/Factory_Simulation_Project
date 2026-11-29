package com.factorysim;

import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.OrderLine;
import com.factorysim.core.model.Vehicle;
import com.factorysim.part2.LifoCarLoader;
import com.factorysim.part2.TripBuilder;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class Part2SmokeTest {
    @Test
    void knapsackBeatsGreedyOnClassicTrapCaseAndLifoHasZeroRehandles() {
        Order o1 = new Order("O1", 1, 50, 10, 60.0, 6, 4, List.of(new OrderLine("SKU-A01", 1)));
        Order o2 = new Order("O2", 1, 50, 20, 45.0, 5, 4, List.of(new OrderLine("SKU-A02", 1)));
        Order o3 = new Order("O3", 1, 50, 30, 45.0, 5, 4, List.of(new OrderLine("SKU-A03", 1)));

        TripBuilder tb = new TripBuilder();
        StatsCounter stats = new StatsCounter();

        List<Order> dp = tb.selectOrdersKnapsackDp(List.of(o1, o2, o3), 10, stats);
        List<Order> greedy = tb.selectOrdersGreedyBaseline(List.of(o1, o2, o3), 10);

        double dpVal = dp.stream().mapToDouble(Order::getPriorityValue).sum();
        double greedyVal = greedy.stream().mapToDouble(Order::getPriorityValue).sum();
        assertEquals(90.0, dpVal, 1e-6);
        assertEquals(60.0, greedyVal, 1e-6);

        Vehicle van = new Vehicle("VAN-1", 10, 10, 0);
        LifoCarLoader loader = new LifoCarLoader();
        loader.loadReverseStopOrder(van, dp);
        int rehandles = loader.simulateUnloadRehandles(van.getCargoStack(), dp, stats);
        assertEquals(0, rehandles);
    }
}
