package io.github.richardmagiday.sysmon.metrics;

/** Recent values for the sparklines. */
public final class History {

    public final RingBuffer cpu;
    public final RingBuffer mem;
    public final RingBuffer rx;
    public final RingBuffer tx;

    public History(int capacity) {
        cpu = new RingBuffer(capacity);
        mem = new RingBuffer(capacity);
        rx = new RingBuffer(capacity);
        tx = new RingBuffer(capacity);
    }

    public void add(Snapshot s) {
        cpu.add(s.cpu());
        mem.add(s.memFraction());
        rx.add(s.rxRate());
        tx.add(s.txRate());
    }
}
