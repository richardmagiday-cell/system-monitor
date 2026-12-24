package io.github.richardmagiday.sysmon.metrics;

/** Fixed-size history of doubles; once full, each add overwrites the oldest value. */
public final class RingBuffer {

    private final double[] data;
    private int start;
    private int size;

    public RingBuffer(int capacity) {
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be positive");
        }
        data = new double[capacity];
    }

    public void add(double value) {
        if (size < data.length) {
            data[(start + size) % data.length] = value;
            size++;
        } else {
            data[start] = value;
            start = (start + 1) % data.length;
        }
    }

    /** Values from oldest to newest. */
    public double[] toArray() {
        double[] out = new double[size];
        for (int i = 0; i < size; i++) {
            out[i] = data[(start + i) % data.length];
        }
        return out;
    }

    public int size() {
        return size;
    }

    public double max() {
        double m = 0;
        for (double v : toArray()) {
            m = Math.max(m, v);
        }
        return m;
    }
}
