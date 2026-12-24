package io.github.richardmagiday.sysmon.alerts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

class AlertEngineTest {

    static final Instant T0 = Instant.parse("2026-12-24T12:00:00Z");

    static Snapshot snap(int second, double cpu, double rootDiskUsed, double load) {
        return new Snapshot(T0.plusSeconds(second), cpu, new double[] {cpu, cpu / 2}, 100, 50, 0, 0, 0, 0,
                List.of(new Snapshot.Disk("/", 1000, (long) (rootDiskUsed * 1000)), new Snapshot.Disk("/data", 1000, 100)),
                List.of(), 10, Duration.ofHours(1), load, "TestOS");
    }

    @Test
    void firesOnlyAfterTheConditionHolds() {
        AlertEngine engine = new AlertEngine(List.of(Rule.parse("cpu > 90% for 3s")));
        assertTrue(engine.evaluate(snap(0, 0.95, 0.5, 1)).isEmpty());
        assertTrue(engine.evaluate(snap(1, 0.97, 0.5, 1)).isEmpty());
        assertTrue(engine.evaluate(snap(2, 0.20, 0.5, 1)).isEmpty(), "a dip restarts the clock");
        assertTrue(engine.evaluate(snap(3, 0.95, 0.5, 1)).isEmpty());
        assertTrue(engine.evaluate(snap(5, 0.95, 0.5, 1)).isEmpty());
        var fired = engine.evaluate(snap(6, 0.99, 0.5, 1));
        assertEquals(1, fired.size());
        assertEquals(AlertEngine.State.FIRING, fired.get(0).state());
        assertEquals(0.99, fired.get(0).value());
        assertEquals(1, engine.firing().size());

        assertTrue(engine.evaluate(snap(7, 0.99, 0.5, 1)).isEmpty(), "reported once, not every sample");
        var resolved = engine.evaluate(snap(8, 0.10, 0.5, 1));
        assertEquals(AlertEngine.State.RESOLVED, resolved.get(0).state());
        assertTrue(engine.firing().isEmpty());
    }

    @Test
    void zeroDurationFiresImmediately() {
        AlertEngine engine = new AlertEngine(List.of(Rule.parse("disk:/ > 90%")));
        assertEquals(1, engine.evaluate(snap(0, 0, 0.95, 1)).size());
    }

    @Test
    void diskRulesPickTheRightDisk() {
        AlertEngine anyDisk = new AlertEngine(List.of(Rule.parse("disk > 50%")));
        assertEquals(1, anyDisk.evaluate(snap(0, 0, 0.6, 1)).size(), "fullest disk is /");
        AlertEngine data = new AlertEngine(List.of(Rule.parse("disk:/data > 50%")));
        assertTrue(data.evaluate(snap(0, 0, 0.6, 1)).isEmpty(), "/data is only 10% full");
        AlertEngine missing = new AlertEngine(List.of(Rule.parse("disk:/nope > 1%")));
        assertTrue(missing.evaluate(snap(0, 0, 0.99, 1)).isEmpty());
    }

    @Test
    void metricsTheOsLacksNeverFire() {
        AlertEngine engine = new AlertEngine(List.of(Rule.parse("load > 0.5"), Rule.parse("swap > 1%")));
        assertTrue(engine.evaluate(snap(0, 0, 0, Double.NaN)).isEmpty(), "no load average, no swap");
    }

    @Test
    void busiestCoreAndLowThresholds() {
        AlertEngine engine = new AlertEngine(List.of(Rule.parse("core > 70%"), Rule.parse("cpu < 10%")));
        var events = engine.evaluate(snap(0, 0.8, 0, 1));
        assertEquals(List.of("core > 70%"), events.stream().map(e -> e.rule().text()).toList());
        events = engine.evaluate(snap(1, 0.05, 0, 1));
        assertEquals(2, events.size(), "core resolves, cpu-low fires");
    }
}
