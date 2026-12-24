package io.github.richardmagiday.sysmon.metrics;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/** What the dashboard shows for one interval. Fractions are 0..1; rates are bytes per second. */
public record Snapshot(Instant at, double cpu, double[] cores, long memTotal, long memUsed, long swapTotal,
                       long swapUsed, double rxRate, double txRate, List<Disk> disks, List<Proc> topProcesses,
                       int processCount, Duration uptime, double loadAverage, String os) {

    public record Disk(String mount, long total, long used) {
        public double usedFraction() {
            return total <= 0 ? 0 : (double) used / total;
        }
    }

    /** @param cpu share of the whole machine's CPU over the interval (0..1) */
    public record Proc(int pid, String name, double cpu, long rssBytes) {
    }

    public double memFraction() {
        return memTotal <= 0 ? 0 : (double) memUsed / memTotal;
    }

    public double swapFraction() {
        return swapTotal <= 0 ? 0 : (double) swapUsed / swapTotal;
    }
}
