package com.factorysim;

import com.factorysim.core.clock.EventQueue;
import com.factorysim.core.clock.SimEvent;
import com.factorysim.core.model.GridPos;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CoreClockTest {
    @Test
    void eventQueueOrdersDeterministicallyByTickAndSequenceAcross1000Events() {
        EventQueue q = new EventQueue();
        Random rng = new Random(42L);

        for (int i = 0; i < 1000; i++) {
            int tick = rng.nextInt(50);
            q.schedule(SimEvent.aisleBlocked(tick, q.nextSequenceId(), new GridPos(tick % 16, i % 24)));
        }

        int drained = 0;
        int prevTick = -1;
        long prevSeq = -1L;

        for (int t = 0; t <= 50; t++) {
            List<SimEvent> due = q.pollAllAt(t);
            for (SimEvent ev : due) {
                assertTrue(ev.tick() > prevTick || (ev.tick() == prevTick && ev.sequenceId() > prevSeq),
                        "Events must be strictly ordered by (tick ASC, sequenceId ASC)");
                prevTick = ev.tick();
                prevSeq = ev.sequenceId();
                drained++;
            }
        }

        assertEquals(1000, drained);
        assertEquals(0, q.size());
    }
}
