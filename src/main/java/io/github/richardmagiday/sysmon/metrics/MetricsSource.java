package io.github.richardmagiday.sysmon.metrics;

/** Where samples come from: the real machine (OSHI) or a fake in tests. */
public interface MetricsSource {

    RawSample read();
}
