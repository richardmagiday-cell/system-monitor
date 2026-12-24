package io.github.richardmagiday.sysmon.metrics;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Turns consecutive raw samples into a {@link Snapshot} of rates and usage. */
public final class Sampler {

    private final int topN;
    private RawSample previous;

    public Sampler(int topN) {
        this.topN = topN;
    }

    /** Returns empty for the very first sample, since rates need two readings. */
    public Optional<Snapshot> next(RawSample current) {
        RawSample prev = previous;
        previous = current;
        if (prev == null) {
            return Optional.empty();
        }
        double seconds = Math.max(1e-3, Duration.between(prev.at(), current.at()).toNanos() / 1e9);

        int cores = Math.min(current.coreBusyTicks().length, prev.coreBusyTicks().length);
        double[] perCore = new double[cores];
        long busySum = 0;
        long totalSum = 0;
        for (int i = 0; i < cores; i++) {
            long busy = Math.max(0, current.coreBusyTicks()[i] - prev.coreBusyTicks()[i]);
            long total = Math.max(0, current.coreTotalTicks()[i] - prev.coreTotalTicks()[i]);
            perCore[i] = total == 0 ? 0 : clamp((double) busy / total);
            busySum += busy;
            totalSum += total;
        }
        double cpu = totalSum == 0 ? 0 : clamp((double) busySum / totalSum);

        List<Snapshot.Disk> disks = current.disks().stream()
                .map(d -> new Snapshot.Disk(d.mount(), d.total(), d.total() - d.usable()))
                .toList();

        return Optional.of(new Snapshot(current.at(), cpu, perCore, current.memTotal(),
                current.memTotal() - current.memAvailable(), current.swapTotal(), current.swapUsed(),
                counterRate(prev.netRxBytes(), current.netRxBytes(), seconds),
                counterRate(prev.netTxBytes(), current.netTxBytes(), seconds),
                disks, topProcesses(prev, current, seconds, Math.max(1, current.coreBusyTicks().length)),
                current.processes().size(), Duration.ofSeconds(current.uptimeSeconds()), current.loadAverage(),
                current.os()));
    }

    /** A counter that went backwards was reset (interface restarted): count that interval as zero. */
    static double counterRate(long before, long after, double seconds) {
        return after < before ? 0 : (after - before) / seconds;
    }

    private List<Snapshot.Proc> topProcesses(RawSample prev, RawSample current, double seconds, int cores) {
        Map<ProcKey, Long> before = new HashMap<>();
        for (var p : prev.processes()) {
            before.put(new ProcKey(p.pid(), p.startTime()), p.cpuMillis());
        }
        List<Snapshot.Proc> procs = new ArrayList<>();
        for (var p : current.processes()) {
            Long was = before.get(new ProcKey(p.pid(), p.startTime()));
            // A process that started during this interval has no baseline yet, so it shows 0% until the next one.
            long used = was == null ? 0 : Math.max(0, p.cpuMillis() - was);
            double share = clamp(used / (seconds * 1000.0 * cores));
            procs.add(new Snapshot.Proc(p.pid(), p.name(), share, p.rssBytes()));
        }
        procs.sort(Comparator.comparingDouble(Snapshot.Proc::cpu).reversed()
                .thenComparing(Comparator.comparingLong(Snapshot.Proc::rssBytes).reversed()));
        return List.copyOf(procs.subList(0, Math.min(topN, procs.size())));
    }

    /** pid alone isn't unique over time: the OS reuses them, so pair it with the start time. */
    private record ProcKey(int pid, long startTime) {
    }

    private static double clamp(double v) {
        return Math.max(0, Math.min(1, v));
    }
}
