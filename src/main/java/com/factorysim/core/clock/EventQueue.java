package com.factorysim.core.clock;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

/** Min-Heap event queue keyed by (tick, sequenceId). Owned by Member 1. */
public class EventQueue {
    private final PriorityQueue<SimEvent> heap = new PriorityQueue<>();
    private long nextSeq = 0L;

    public long nextSequenceId() {
        return nextSeq++;
    }

    public void schedule(SimEvent event) {
        heap.offer(event);
    }

    public List<SimEvent> pollAllAt(int tick) {
        List<SimEvent> due = new ArrayList<>();
        while (!heap.isEmpty() && heap.peek().tick() <= tick) {
            due.add(heap.poll());
        }
        return due;
    }

    public boolean isEmpty() {
        return heap.isEmpty();
    }

    public int size() {
        return heap.size();
    }

    public void clear() {
        heap.clear();
        nextSeq = 0L;
    }
}
