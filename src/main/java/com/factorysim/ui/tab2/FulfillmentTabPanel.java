package com.factorysim.ui.tab2;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.GridPos;
import com.factorysim.core.model.Order;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.StockAllocation;
import com.factorysim.core.model.Vehicle;
import com.factorysim.core.model.WarehouseGrid;
import com.factorysim.core.stubs.MockInboundStub;
import com.factorysim.part2.FulfillmentEngineImpl;
import com.factorysim.part2.OrderIntakeQueue;
import com.factorysim.part2.Part2FixtureLoader;
import com.factorysim.part2.Part2Validator;
import com.factorysim.part2.PickTourSolver;
import com.factorysim.part2.SShapeBaseline;
import com.factorysim.part2.TripBuilder;
import com.factorysim.part3.CityGraph;
import com.factorysim.ui.common.EventLogPanel;
import com.factorysim.ui.common.KpiCardPanel;
import com.factorysim.ui.common.ValidatorBadgePanel;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.util.ArrayList;
import java.util.List;

/** [M2-2.x / M2-3.3] 3-panel fulfillment & LIFO car loading workspace with Week-2 standalone benchmark demo. */
public class FulfillmentTabPanel extends JPanel {
    private final EventLogPanel eventLog = new EventLogPanel();
    private final KpiCardPanel walkDistCard = new KpiCardPanel("Picker Walk (A*+2-Opt vs S-Shape)", "--");
    private final KpiCardPanel knapsackCard = new KpiCardPanel("Knapsack DP vs. Greedy Value", "--");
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
        loadSampleBtn.addActionListener(e -> runStandaloneWeek2Demo());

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

    private void runStandaloneWeek2Demo() {
        WarehouseGrid grid = ScenarioLoader.loadWarehouse("/scenarios/demo_small/warehouse_layout.json");
        CityGraph city = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        MockInboundStub inboundStub = new MockInboundStub(grid);
        FulfillmentEngineImpl engine = new FulfillmentEngineImpl(inboundStub, 2);
        engine.setCityGraph(city);

        List<Order> orders = Part2FixtureLoader.loadOrders("/scenarios/demo_small/orders_sample.json");
        for (Order o : orders) {
            engine.submitOrder(o, o.getArrivalTick());
        }

        StatsCounter stats = new StatsCounter();
        List<OrderIntakeQueue.ReservationOutcome> outcomes = engine.processPendingIntake();
        engine.assignAndPlanReservedPicks(stats);

        int proposedWalk = 0;
        int sShapeWalk = 0;
        for (Picker p : engine.getPickers()) {
            PickTourSolver.TourPlan plan = engine.getActiveTours().get(p.getPickerId());
            if (plan != null) {
                proposedWalk += plan.twoOptSteps();
                List<GridPos> pickTiles = new ArrayList<>();
                for (StockAllocation s : plan.orderedStops()) {
                    pickTiles.add(s.accessTile());
                }
                SShapeBaseline.SShapeResult base = engine.getSShapeBaseline()
                        .evaluateSShapeTour(grid, grid.getDockPos(), pickTiles, engine.getPathfinder(), new StatsCounter());
                sShapeWalk += base.totalWalkSteps();
            }
        }

        double pctSaved = (sShapeWalk > 0) ? (100.0 * (sShapeWalk - proposedWalk) / sShapeWalk) : 0.0;
        walkDistCard.setValue(String.format("%d vs %d (-%.1f%%)", proposedWalk, sShapeWalk, pctSaved));

        TripBuilder tb = engine.getTripBuilder();
        List<Vehicle> dpFleet = List.of(new Vehicle("VAN-1", 22, 20, 0), new Vehicle("VAN-2", 22, 20, 0));
        List<Vehicle> greedyFleet = List.of(new Vehicle("VAN-1", 22, 20, 0), new Vehicle("VAN-2", 22, 20, 0));
        TripBuilder.TripBuildResult dpRes = tb.buildFleetTrips(orders, dpFleet, city, true, 10, stats);
        TripBuilder.TripBuildResult greedyRes = tb.buildFleetTrips(orders, greedyFleet, city, false, 10, new StatsCounter());
        knapsackCard.setValue(String.format("DP %.0f vs Greedy %.0f", dpRes.totalPriorityValue(), greedyRes.totalPriorityValue()));

        eventLog.appendLine("--- Standalone Wk-2 Demo (" + outcomes.size() + " orders) ---");
        eventLog.appendLine(String.format("Intake: %d reserved, %d backordered",
                engine.getIntakeQueue().reservedCount(), engine.getIntakeQueue().backorderCount()));
        eventLog.appendLine(String.format("Walk: A*+2-Opt=%d steps vs S-Shape=%d steps (A* nodes=%d)",
                proposedWalk, sShapeWalk, stats.nodesExpanded));
        eventLog.appendLine(String.format("Trips: DP=%.1f (%d deferred) vs Greedy=%.1f",
                dpRes.totalPriorityValue(), dpRes.deferredOrders().size(), greedyRes.totalPriorityValue()));

        ValidationReport val = new Part2Validator().verify(grid, engine.getPickers(), 0);
        validatorBadge.update(val);
    }
}
