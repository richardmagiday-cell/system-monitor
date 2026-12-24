package io.github.richardmagiday.sysmon.metrics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.richardmagiday.sysmon.metrics.RawSample.DiskUsage;
import io.github.richardmagiday.sysmon.metrics.RawSample.ProcessTimes;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class SamplerTest {

    static final Instant T0 = Instant.parse("2026-12-24T12:00:00Z");

    static RawSample sample(double second, long[] busy, long[] total, long rx, long tx, List<ProcessTimes> procs) {
        return new RawSample(T0.plusMillis((long) (second * 1000)), busy, total, 16L << 30, 6L << 30, 4L << 30, 1L << 30,
                rx, tx, List.of(new DiskUsage("/", 500L << 30, 125L << 30)), procs, 3600, 0.75, "TestOS 1.0");
    }

    @Test
    void firstSampleHasNothingToCompareWith() {
        Sampler s = new Sampler(5);
        assertTrue(s.next(sample(0, new long[] {0}, new long[] {0}, 0, 0, List.of())).isEmpty());
    }

    @Test
    void cpuMemoryNetworkAndDisk() {
        Sampler s = new Sampler(5);
        s.next(sample(0, new long[] {100, 100}, new long[] {1000, 1000}, 1_000_000, 50_000, List.of()));
        Snapshot snap = s.next(sample(2, new long[] {175, 100}, new long[] {1100, 1100},
                1_000_000 + 4_000_000, 50_000 + 1_000, List.of())).orElseThrow();

        assertArrayEquals(new double[] {0.75, 0.0}, snap.cores(), 1e-9);
        assertEquals(0.375, snap.cpu(), 1e-9, "busy 75 of 200 ticks across both cores");
        assertEquals(10L << 30, snap.memUsed());
        assertEquals(10.0 / 16, snap.memFraction(), 1e-9);
        assertEquals(0.25, snap.swapFraction(), 1e-9);
        assertEquals(2_000_000, snap.rxRate(), 1e-6);
        assertEquals(500, snap.txRate(), 1e-6);
        assertEquals(0.75, snap.disks().get(0).usedFraction(), 1e-9);
        assertEquals(3600, snap.uptime().getSeconds());
    }

    @Test
    void resetCountersGiveZeroNotNegative() {
        assertEquals(0, Sampler.counterRate(5000, 100, 1));
        Sampler s = new Sampler(5);
        s.next(sample(0, new long[] {500}, new long[] {1000}, 9_000, 9_000, List.of()));
        Snapshot snap = s.next(sample(1, new long[] {10}, new long[] {20}, 100, 100, List.of())).orElseThrow();
        assertEquals(0, snap.rxRate());
        assertEquals(0, snap.cpu(), "cpu tick counters going backwards are treated as an idle interval");
    }

    @Test
    void topProcessesByShareOfTheWholeMachine() {
        Sampler s = new Sampler(2);
        s.next(sample(0, new long[] {0, 0}, new long[] {0, 0}, 0, 0, List.of(
                new ProcessTimes(10, "java", 1_000, 300 << 20, 111),
                new ProcessTimes(20, "chrome", 5_000, 900 << 20, 222),
                new ProcessTimes(30, "idle-daemon", 0, 10 << 20, 333))));
        Snapshot snap = s.next(sample(2, new long[] {0, 0}, new long[] {0, 0}, 0, 0, List.of(
                new ProcessTimes(10, "java", 1_000 + 3_000, 300 << 20, 111),  // 3 s of CPU in 2 s on 2 cores = 75%
                new ProcessTimes(20, "chrome", 5_000 + 1_000, 900 << 20, 222),  // 25%
                new ProcessTimes(30, "idle-daemon", 0, 10 << 20, 333),
                new ProcessTimes(40, "new-proc", 99_000, 1 << 20, 444)))).orElseThrow();
        assertEquals(List.of("java", "chrome"), snap.topProcesses().stream().map(Snapshot.Proc::name).toList());
        assertEquals(0.75, snap.topProcesses().get(0).cpu(), 1e-9);
        assertEquals(0.25, snap.topProcesses().get(1).cpu(), 1e-9);
        assertEquals(4, snap.processCount());
    }

    @Test
    void reusedPidIsANewProcess() {
        Sampler s = new Sampler(1);
        s.next(sample(0, new long[] {0}, new long[] {0}, 0, 0, List.of(new ProcessTimes(10, "old", 50_000, 1, 1))));
        Snapshot snap = s.next(sample(1, new long[] {0}, new long[] {0}, 0, 0,
                List.of(new ProcessTimes(10, "new", 50_500, 1, 2)))).orElseThrow();
        assertEquals(0, snap.topProcesses().get(0).cpu(), "different start time, so no baseline");
    }
}
