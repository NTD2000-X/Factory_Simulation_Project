package com.factorysim.part2;

import com.factorysim.core.model.GridPos;

import java.util.List;

/** [M2-2.1] Classic S-Shape / Return warehouse routing baseline for comparison against A* + 2-Opt. */
public class SShapeBaseline {
    public List<GridPos> computeSShapeTour(GridPos dock, List<GridPos> pickTiles) {
        // TODO [M2-2.1]: Traverse every aisle containing a pick end-to-end in alternating directions
        return pickTiles;
    }
}
