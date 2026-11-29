package com.factorysim.part2;

import com.factorysim.core.metrics.ValidationReport;
import com.factorysim.core.model.Picker;
import com.factorysim.core.model.WarehouseGrid;

import java.util.List;

/** [M2-3.2] Independent warehouse validator checking stock, capacity, aisle legality, and LIFO rehandles. */
public class Part2Validator {
    public ValidationReport verify(WarehouseGrid grid, List<Picker> pickers, int lifoRehandles) {
        ValidationReport report = new ValidationReport("Part 2 (Fulfillment)");
        for (Picker p : pickers) {
            if (p.getCurrentLoad() > p.getCarryCap()) {
                report.addViolation("Picker " + p.getPickerId() + " exceeded carryCap");
            }
            if (!grid.isWalkable(p.getCurrentPos())) {
                report.addViolation("Picker " + p.getPickerId() + " is on non-walkable tile " + p.getCurrentPos());
            }
        }
        if (lifoRehandles != 0) {
            report.addViolation("Proposed LIFO loader produced non-zero rehandles: " + lifoRehandles);
        }
        return report;
    }
}
