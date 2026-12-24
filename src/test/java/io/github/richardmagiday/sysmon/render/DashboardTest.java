package io.github.richardmagiday.sysmon.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.richardmagiday.sysmon.alerts.AlertEngine;
import io.github.richardmagiday.sysmon.alerts.Rule;
import io.github.richardmagiday.sysmon.metrics.History;
import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class DashboardTest {

    static Snapshot snapshot() {
        List<Snapshot.Proc> procs = IntStream.range(0, 12)
                .mapToObj(i -> new Snapshot.Proc(1000 + i, i == 0 ? "a-process-with-a-really-long-name-indeed.exe" : "proc" + i,
                        0.5 / (i + 1), (100L + i) << 20))
                .toList();
        return new Snapshot(Instant.parse("2026-12-24T12:00:05Z"), 0.425, new double[] {0.9, 0.1, 0.5, 0.3, 0.2, 0.0, 1.0, 0.6},
                16L << 30, 10L << 30, 4L << 30, 1L << 30, 2_097_152, 500,
                List.of(new Snapshot.Disk("/", 500L << 30, 375L << 30), new Snapshot.Disk("/mnt/backup", 2L << 40, 1L << 39)),
                procs, 312, Duration.ofMinutes(187), 0.75, "Ubuntu 24.04");
    }

    static History history() {
        History h = new History(60);
        for (int i = 0; i < 40; i++) {
            h.cpu.add((i % 10) / 10.0);
            h.rx.add(i * 1000);
            h.tx.add(100);
            h.mem.add(0.6);
        }
        return h;
    }

    @ParameterizedTest
    @CsvSource({"40,20", "80,24", "120,40", "200,60"})
    void everyLineFitsTheTerminal(int width, int height) {
        for (boolean color : new boolean[] {false, true}) {
            List<String> lines = new Dashboard(color, ZoneOffset.UTC).render(snapshot(), history(),
                    List.of(Rule.parse("cpu > 40%")), List.of(), width, height);
            assertTrue(lines.size() <= height, lines.size() + " lines for height " + height);
            for (String line : lines) {
                assertTrue(Dashboard.visibleLength(line) <= width, "too wide (" + width + "): " + line);
            }
        }
    }

    @Test
    void showsTheImportantNumbers() {
        String screen = String.join("\n", new Dashboard(false, ZoneOffset.UTC)
                .render(snapshot(), history(), List.of(), List.of(), 100, 50));
        assertTrue(screen.contains("Ubuntu 24.04"));
        assertTrue(screen.contains("up 3h 07m"));
        assertTrue(screen.contains("load 0.75"));
        assertTrue(screen.contains("12:00:05"));
        assertTrue(screen.contains(" 42.5%"));
        assertTrue(screen.contains("10.0 GiB / 16.0 GiB"));
        assertTrue(screen.contains("↓ 2.00 MiB/s"));
        assertTrue(screen.contains("↑ 500 B/s"));
        assertTrue(screen.contains("/mnt/backup"));
        assertTrue(screen.contains("PROCESSES (312)"));
        assertTrue(screen.contains("a-process-with-a-really-long-name-indeed.exe"));
        assertFalse(screen.contains("\u001b"), "no colour codes when colour is off");
        assertFalse(screen.contains("ALERTS"), "no alert section without alerts");
    }

    @Test
    void oneShotOutputKeepsTheNumbersVisible() {
        for (int width : new int[] {80, 100, 120}) {
            String screen = String.join("\n", new Dashboard(false, ZoneOffset.UTC, false)
                    .render(snapshot(), history(), List.of(), List.of(), width, 60));
            assertTrue(screen.contains("10.0 GiB / 16.0 GiB"), "memory figures at width " + width);
            assertTrue(screen.contains("1.00 GiB / 4.00 GiB"), "swap figures at width " + width);
            assertFalse(screen.contains("Ctrl+C"));
        }
    }

    @Test
    void processListShrinksToFitHeight() {
        var dash = new Dashboard(false, ZoneOffset.UTC);
        java.util.function.Predicate<String> processRow = l -> l.matches("\\s+10\\d\\d\\s.*");  // pids 1000-1011
        long tall = dash.render(snapshot(), history(), List.of(), List.of(), 100, 60).stream().filter(processRow).count();
        long short_ = dash.render(snapshot(), history(), List.of(), List.of(), 100, 26).stream().filter(processRow).count();
        assertEquals(12, tall);
        assertTrue(short_ > 0 && short_ < tall, "got " + short_);
    }

    @Test
    void alertsSectionAndColours() {
        Rule rule = Rule.parse("cpu > 40%");
        var event = new AlertEngine.Event(Instant.parse("2026-12-24T11:59:00Z"), rule, AlertEngine.State.FIRING, 0.5);
        List<String> lines = new Dashboard(true, ZoneOffset.UTC).render(snapshot(), history(), List.of(rule),
                List.of(event), 100, 60);
        String screen = String.join("\n", lines);
        assertTrue(screen.contains("● FIRING   cpu > 40%"));
        assertTrue(screen.contains("11:59:00  firing  cpu > 40%"));
        String diskLine = lines.stream().filter(l -> l.contains("   /  ")).findFirst().orElseThrow();
        assertTrue(diskLine.startsWith(Dashboard.YELLOW), "75% full is shown in the warning colour");
        String memLine = lines.stream().filter(l -> l.contains("MEM")).findFirst().orElseThrow();
        assertTrue(memLine.startsWith(Dashboard.CYAN));
    }

    @Test
    void unknownMemoryShowsADash() {
        Snapshot s = snapshot();
        Snapshot noRss = new Snapshot(s.at(), s.cpu(), s.cores(), s.memTotal(), s.memUsed(), 0, 0, 0, 0, List.of(),
                List.of(new Snapshot.Proc(7, "svc", 0.1, -1)), 1, s.uptime(), Double.NaN, s.os());
        String screen = String.join("\n", new Dashboard(false, ZoneOffset.UTC).render(noRss, history(), List.of(), List.of(), 80, 40));
        assertTrue(screen.contains("svc"));
        assertTrue(screen.matches("(?s).*svc\\s+10\\.0%\\s+—.*"));
        assertFalse(screen.contains("SWAP"), "no swap line without swap");
        assertFalse(screen.contains("load"), "no load average on systems without one");
    }
}
