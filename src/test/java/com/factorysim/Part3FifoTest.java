package com.factorysim;

import com.factorysim.core.io.ScenarioLoader;
import com.factorysim.core.metrics.StatsCounter;
import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.RouteLeg;
import com.factorysim.core.model.TrafficEvent;
import com.factorysim.part3.CityGraph;
import com.factorysim.part3.FifoCostModel;
import com.factorysim.part3.Part3Validator;
import com.factorysim.part3.TdAStarSolver;
import com.factorysim.part3.TdDijkstraSolver;
import com.factorysim.part3.TramSchedule;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Part3FifoTest {
    @Test
    void fifoHoldsAndTdAStarMatchesTdDijkstraExactly() {
        CityGraph graph = ScenarioLoader.loadCityGraph("/scenarios/demo_small/city_graph.json");
        FifoCostModel costModel = new FifoCostModel(new TramSchedule(graph.getTramLines()));
        costModel.addJam(new TrafficEvent("JAM-1", TrafficEvent.TrafficEventType.JAM, 0, null, 3.0, 10, 40));

        ValidationReport fifo = new Part3Validator().verifyFifo(graph, costModel, 120);
        assertTrue(fifo.isValid(), () -> "FIFO violations: " + fifo.getViolations());

        StatsCounter sDijk = new StatsCounter();
        StatsCounter sAStar = new StatsCounter();
        RouteLeg legDijk = new TdDijkstraSolver().solve(graph, costModel, 0, 199, 10, sDijk);
        RouteLeg legAStar = new TdAStarSolver().solve(graph, costModel, 0, 199, 10, sAStar);

        assertEquals(legDijk.arriveTick(), legAStar.arriveTick());
        assertTrue(sAStar.nodesExpanded <= sDijk.nodesExpanded);
    }
}
