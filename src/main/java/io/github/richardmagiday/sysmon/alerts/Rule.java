package io.github.richardmagiday.sysmon.alerts;

import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.time.Duration;
import java.util.Locale;
import java.util.OptionalDouble;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * An alert rule such as {@code cpu > 90% for 30s}.
 *
 * <pre>
 *   rule     := metric op number [unit] ["for" duration]
 *   metric   := cpu | core | mem | swap | disk | disk:MOUNT | net.rx | net.tx | load
 *   op       := &gt; | &gt;= | &lt; | &lt;=
 *   unit     := %  (cpu, core, mem, swap, disk)
 *             | B/s, KiB/s, MiB/s, GiB/s, KB/s, MB/s, GB/s  (net.rx, net.tx; "/s" optional)
 *   duration := number (ms | s | m | h)
 * </pre>
 * {@code core} is the busiest single core and {@code disk} the fullest disk.
 * Thresholds are stored in base units: fractions for percentages, bytes per second for rates.
 */
public record Rule(String text, Metric metric, String mount, Op op, double threshold, Duration holdFor) {

    public enum Metric { CPU, CORE, MEM, SWAP, DISK, NET_RX, NET_TX, LOAD }

    public enum Op {
        GT(">"), GE(">="), LT("<"), LE("<=");

        final String symbol;

        Op(String symbol) {
            this.symbol = symbol;
        }

        boolean test(double value, double threshold) {
            return switch (this) {
                case GT -> value > threshold;
                case GE -> value >= threshold;
                case LT -> value < threshold;
                case LE -> value <= threshold;
            };
        }
    }

    private static final Pattern SYNTAX = Pattern.compile(
            "\\s*(?<metric>[a-z.]+)(?::(?<mount>\\S+))?\\s*(?<op>>=|<=|>|<)\\s*(?<num>\\d+(?:\\.\\d+)?)\\s*(?<unit>%|[kmgt]?i?b(?:/s)?)?"
                    + "(?:\\s+for\\s+(?<dur>\\d+(?:\\.\\d+)?)\\s*(?<durUnit>ms|s|m|h))?\\s*",
            Pattern.CASE_INSENSITIVE);

    public static Rule parse(String text) {
        Matcher m = SYNTAX.matcher(text);
        if (!m.matches()) {
            throw new IllegalArgumentException("can't read alert rule \"" + text
                    + "\"; expected something like \"cpu > 90% for 30s\" or \"net.rx > 50MiB/s\"");
        }
        Metric metric = switch (m.group("metric").toLowerCase(Locale.ROOT)) {
            case "cpu" -> Metric.CPU;
            case "core" -> Metric.CORE;
            case "mem", "memory" -> Metric.MEM;
            case "swap" -> Metric.SWAP;
            case "disk" -> Metric.DISK;
            case "net.rx", "rx" -> Metric.NET_RX;
            case "net.tx", "tx" -> Metric.NET_TX;
            case "load" -> Metric.LOAD;
            default -> throw new IllegalArgumentException("unknown metric \"" + m.group("metric")
                    + "\" in \"" + text + "\"; use cpu, core, mem, swap, disk, net.rx, net.tx or load");
        };
        String mount = m.group("mount");
        if (mount != null && metric != Metric.DISK) {
            throw new IllegalArgumentException("only disk takes a mount point, as in disk:/home");
        }
        Op op = switch (m.group("op")) {
            case ">" -> Op.GT;
            case ">=" -> Op.GE;
            case "<" -> Op.LT;
            default -> Op.LE;
        };
        double number = Double.parseDouble(m.group("num"));
        String unit = m.group("unit") == null ? "" : m.group("unit").toLowerCase(Locale.ROOT);
        double threshold = switch (metric) {
            case CPU, CORE, MEM, SWAP, DISK -> {
                if (!unit.equals("%")) {
                    throw new IllegalArgumentException(m.group("metric") + " is a percentage: write e.g. 90%");
                }
                if (number > 100) {
                    throw new IllegalArgumentException("a percentage can't be over 100: " + text);
                }
                yield number / 100;
            }
            case NET_RX, NET_TX -> number * bytesPerUnit(unit, text);
            case LOAD -> {
                if (!unit.isEmpty()) {
                    throw new IllegalArgumentException("load is a plain number, as in load > 4");
                }
                yield number;
            }
        };
        Duration hold = Duration.ZERO;
        if (m.group("dur") != null) {
            double amount = Double.parseDouble(m.group("dur"));
            long millis = (long) (amount * switch (m.group("durUnit").toLowerCase(Locale.ROOT)) {
                case "ms" -> 1;
                case "s" -> 1000;
                case "m" -> 60_000;
                default -> 3_600_000;
            });
            hold = Duration.ofMillis(millis);
        }
        return new Rule(text.strip(), metric, mount, op, threshold, hold);
    }

    private static double bytesPerUnit(String unit, String text) {
        String u = unit.replace("/s", "");
        return switch (u) {
            case "b" -> 1;
            case "kb" -> 1e3;
            case "mb" -> 1e6;
            case "gb" -> 1e9;
            case "kib" -> 1024;
            case "mib" -> 1024 * 1024;
            case "gib" -> 1024.0 * 1024 * 1024;
            case "" -> throw new IllegalArgumentException("network rules need a unit, as in net.rx > 10MiB/s: " + text);
            default -> throw new IllegalArgumentException("unknown rate unit \"" + unit + "\" in " + text);
        };
    }

    /** The current value this rule watches, or empty if it doesn't apply (no such disk, no load average). */
    public OptionalDouble valueIn(Snapshot s) {
        return switch (metric) {
            case CPU -> OptionalDouble.of(s.cpu());
            case CORE -> java.util.Arrays.stream(s.cores()).max();
            case MEM -> OptionalDouble.of(s.memFraction());
            case SWAP -> s.swapTotal() > 0 ? OptionalDouble.of(s.swapFraction()) : OptionalDouble.empty();
            case DISK -> s.disks().stream()
                    .filter(d -> mount == null || d.mount().equalsIgnoreCase(mount))
                    .mapToDouble(Snapshot.Disk::usedFraction).max();
            case NET_RX -> OptionalDouble.of(s.rxRate());
            case NET_TX -> OptionalDouble.of(s.txRate());
            case LOAD -> Double.isNaN(s.loadAverage()) ? OptionalDouble.empty() : OptionalDouble.of(s.loadAverage());
        };
    }

    public boolean breachedBy(double value) {
        return op.test(value, threshold);
    }
}
