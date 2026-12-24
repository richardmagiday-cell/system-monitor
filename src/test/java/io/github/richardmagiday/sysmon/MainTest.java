package io.github.richardmagiday.sysmon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.richardmagiday.sysmon.metrics.RawSample;
import io.github.richardmagiday.sysmon.output.CsvLog;
import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class MainTest {

    @Test
    void parsesOptions() {
        var o = Main.parse(new String[] {"-i", "2.5", "--alert", "cpu > 90% for 30s", "-a", "mem > 80%", "--top", "5",
            "--no-color", "--once", "--json"});
        assertEquals(2.5, o.intervalSeconds());
        assertEquals(2, o.rules().size());
        assertEquals(5, o.top());
        assertFalse(o.color());
        assertTrue(o.once() && o.json());
        assertNull(Main.parse(new String[] {"--help"}));
    }

    @Test
    void badOptionsAreExplained() {
        assertEquals("unknown option --fast", assertThrows(IllegalArgumentException.class,
                () -> Main.parse(new String[] {"--fast"})).getMessage());
        assertEquals("--alert needs a value", assertThrows(IllegalArgumentException.class,
                () -> Main.parse(new String[] {"--alert"})).getMessage());
        assertEquals("--json only works with --once", assertThrows(IllegalArgumentException.class,
                () -> Main.parse(new String[] {"--json"})).getMessage());
        assertThrows(IllegalArgumentException.class, () -> Main.parse(new String[] {"-i", "0.01"}));
        assertThrows(IllegalArgumentException.class, () -> Main.parse(new String[] {"-a", "cpu > lots"}));
    }

    /** A fake machine whose CPU is 80% busy and whose memory is half used. */
    static final class FakeSource implements io.github.richardmagiday.sysmon.metrics.MetricsSource {
        final AtomicInteger reads = new AtomicInteger();

        @Override
        public RawSample read() {
            int n = reads.getAndIncrement();
            return new RawSample(Instant.parse("2026-12-24T12:00:00Z").plusMillis(n * 200L),
                    new long[] {n * 80L}, new long[] {n * 100L}, 8L << 30, 4L << 30, 0, 0, n * 1000L, n * 10L,
                    List.of(new RawSample.DiskUsage("/", 100L << 30, 40L << 30)),
                    List.of(new RawSample.ProcessTimes(1, "init \"quoted\"", n * 10L, 1 << 20, 1)), 7200, Double.NaN, "FakeOS");
        }
    }

    static String run(String... args) throws Exception {
        var bytes = new ByteArrayOutputStream();
        int status = Main.once(Main.parse(args), new FakeSource(), new PrintStream(bytes, true, StandardCharsets.UTF_8));
        return status + "\n" + bytes.toString(StandardCharsets.UTF_8);
    }

    @Test
    void onceAsTextWithAFiringAlert() throws Exception {
        String result = run("--once", "-i", "0.2", "--no-color", "-a", "cpu > 75%", "-a", "mem > 90%");
        assertTrue(result.startsWith("1\n"), "exit status 1 because an alert fires");
        assertTrue(result.contains(" 80.0%"));
        assertTrue(result.contains("FakeOS"));
        assertTrue(result.contains("● FIRING   cpu > 75%"));
        assertFalse(result.contains("mem > 90%"));
        assertFalse(result.contains("Ctrl+C"));
        assertTrue(result.lines().noneMatch(l -> l.endsWith(" ")), "no trailing padding in piped output");
    }

    @Test
    void onceAsJson() throws Exception {
        String result = run("--once", "-i", "0.2", "--json", "-a", "disk > 30%");
        assertTrue(result.startsWith("1\n"));
        String json = result.substring(2).strip();
        assertTrue(json.startsWith("{\"time\":\"2026-12-24T12:00:00.200Z\",\"os\":\"FakeOS\""), json);
        assertTrue(json.contains("\"cpu\":0.8,"));
        assertTrue(json.contains("\"loadAverage\":null"));
        assertTrue(json.contains("\"network\":{\"rxBytesPerSecond\":5000,\"txBytesPerSecond\":50}"));
        assertTrue(json.contains("\"name\":\"init \\\"quoted\\\"\""));
        assertTrue(json.endsWith("\"firingAlerts\":[\"disk > 30%\"]}"));
    }

    @Test
    void csvLogAppendsWithOneHeader(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("metrics.csv");
        run("--once", "-i", "0.2", "--log", file.toString());
        run("--once", "-i", "0.2", "--log", file.toString(), "-a", "cpu > 50%");
        List<String> lines = Files.readAllLines(file);
        assertEquals(3, lines.size());
        assertEquals(CsvLog.HEADER, lines.get(0));
        assertEquals("2026-12-24T12:00:00.200Z,0.8000,4294967296,8589934592,0,5000,50,,0", lines.get(1));
        assertTrue(lines.get(2).endsWith(",1"));
    }
}
