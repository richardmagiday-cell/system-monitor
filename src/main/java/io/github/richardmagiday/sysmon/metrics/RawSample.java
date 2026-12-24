package io.github.richardmagiday.sysmon.metrics;

import java.time.Instant;
import java.util.List;

/**
 * One reading of the machine's counters. CPU ticks, network bytes and process
 * CPU time only ever grow, so a single sample says little: {@link Sampler}
 * compares two samples to get rates.
 *
 * @param coreBusyTicks  per logical core, cumulative non-idle ticks
 * @param coreTotalTicks per logical core, cumulative ticks of every kind
 * @param loadAverage    1-minute load average, or NaN where the OS has none (Windows)
 */
public record RawSample(Instant at, long[] coreBusyTicks, long[] coreTotalTicks, long memTotal, long memAvailable,
                        long swapTotal, long swapUsed, long netRxBytes, long netTxBytes, List<DiskUsage> disks,
                        List<ProcessTimes> processes, long uptimeSeconds, double loadAverage, String os) {

    public record DiskUsage(String mount, long total, long usable) {
    }

    /** @param cpuMillis cumulative kernel + user CPU time; {@code startTime} tells reused pids apart */
    public record ProcessTimes(int pid, String name, long cpuMillis, long rssBytes, long startTime) {
    }
}
