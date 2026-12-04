package com.factorysim.ui.tab2;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.OrderIntakeQueue;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.Part2Validator;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.List;

/** [M2-1.1 / M2-3.3] 3-panel fulfillment & LIFO car loading workspace with Week-1 standalone sample loader. */
public class FulfillmentTabPanel extends JPanel {
    private final EventLogPanel eventLog = new EventLogPanel();
    private final KpiCardPanel walkDistCard = new KpiCardPanel("Reserved / Backordered (Wk 1)", "--");
    private final KpiCardPanel knapsackCard = new KpiCardPanel("Knapsack vs. Greedy Value", "--");
    private final KpiCardPanel lifoCard = new KpiCardPanel("LIFO Unloading Rehandles", "0 vs. --");
    private final ValidatorBadgePanel validatorBadge = new ValidatorBadgePanel();

    public FulfillmentTabPanel() {
        setLayout(new BorderLayout(8, 8));
        setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));

        JPanel leftDock = new JPanel(new BorderLayout(0, 8));
        leftDock.setPreferredSize(new Dimension(280, 740));
        JPanel controls = new JPanel();
        controls.setLayout(new BoxLayout(controls, BoxLayout.Y_AXIS));

        JButton loadSampleBtn = new JButton("Load Standalone Sample");
        loadSampleBtn.addActionListener(e -> runStandaloneWeek1Sample());

        controls.add(loadSampleBtn);
        controls.add(new JButton("Inject Rush Order"));
        controls.add(new JButton("Toggle Block Aisle Mode"));
        leftDock.add(controls, BorderLayout.NORTH);
        leftDock.add(eventLog, BorderLayout.SOUTH);

        JPanel centerWrap = new JPanel(new BorderLayout(0, 8));
        centerWrap.add(new PickerCanvas(), BorderLayout.CENTER);
        centerWrap.add(new LifoStackView(), BorderLayout.SOUTH);

        JPanel rightDock = new JPanel();
        rightDock.setPreferredSize(new Dimension(340, 740));
        rightDock.setLayout(new BoxLayout(rightDock, BoxLayout.Y_AXIS));
        rightDock.add(walkDistCard);
        rightDock.add(knapsackCard);
        rightDock.add(lifoCard);
        rightDock.add(validatorBadge);

        add(leftDock, BorderLayout.WEST);
        add(centerWrap, BorderLayout.CENTER);
        add(rightDock, BorderLayout.EAST);
    }

    private void runStandaloneWeek1Sample() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        MockInboundStub inboundStub = new MockInboundStub(grid);
        FulfillmentEngineImpl engine = new FulfillmentEngineImpl(inboundStub, 2);
        List<Order> orders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");

        for (Order o : orders) {
            engine.submitOrder(o, o.getArrivalTick());
        }
        List<OrderIntakeQueue.ReservationOutcome> outcomes = engine.processPendingIntake();

        eventLog.appendLine("--- Standalone Wk-1 Intake (" + orders.size() + " orders) ---");
        for (OrderIntakeQueue.ReservationOutcome out : outcomes) {
            String suffix = out.reason().isEmpty() ? ("allocs=" + out.allocations().size()) : out.reason();
            eventLog.appendLine(String.format("%s (dl=%d) -> %s [%s]",
                    out.order().getOrderId(), out.order().getDeadlineTick(), out.resultingState(), suffix));
        }

        OrderIntakeQueue iq = engine.getIntakeQueue();
        walkDistCard.setValue(iq.reservedCount() + " reserved / " + iq.backorderCount() + " backordered");

        StatsCounter stats = new StatsCounter();
        var trips = engine.buildTrips(orders, List.of(new com.factorysim.core.model.Vehicle("VAN-1", 30, 20, 0)), stats);
        double dpVal = trips.isEmpty() ? 0.0 : trips.get(0).totalValue();
        knapsackCard.setValue(String.format("DP %.1f (cap=30)", dpVal));

        ValidationReport val = new Part2Validator().verify(grid, engine.getPickers(), 0);
        validatorBadge.update(val);
    }
}
