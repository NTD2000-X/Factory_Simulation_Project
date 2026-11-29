package com.factorysim;

import com.factorysim.core.clock.EventQueue;
import com.factorysim.core.clock.SimEvent;
import com.factorysim.core.model.GridPos;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CoreClockTest {
    @Test
    void eventQueueOrdersDeterministicallyByTickAndSequence() {
        EventQueue q = new EventQueue();
        q.schedule(SimEvent.aisleBlocked(10, q.nextSequenceId(), new GridPos(3, 4)));
        q.schedule(SimEvent.aisleBlocked(5, q.nextSequenceId(), new GridPos(1, 2)));
        q.schedule(SimEvent.aisleBlocked(5, q.nextSequenceId(), new GridPos(2, 3)));

        List<SimEvent> t5 = q.pollAllAt(5);
        assertEquals(2, t5.size());
        assertEquals(new GridPos(1, 2), t5.get(0).gridPos());
        assertEquals(new GridPos(2, 3), t5.get(1).gridPos());
        assertEquals(1, q.size());
    }
}
