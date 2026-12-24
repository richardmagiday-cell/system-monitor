package io.github.richardmagiday.sysmon;

import io.github.richardmagiday.sysmon.alerts.AlertEngine;
import io.github.richardmagiday.sysmon.alerts.Rule;
import io.github.richardmagiday.sysmon.metrics.History;
import io.github.richardmagiday.sysmon.metrics.MetricsSource;
import io.github.richardmagiday.sysmon.metrics.OshiSource;
import io.github.richardmagiday.sysmon.metrics.Sampler;
import io.github.richardmagiday.sysmon.metrics.Snapshot;
import io.github.richardmagiday.sysmon.output.CsvLog;
import io.github.richardmagiday.sysmon.output.Json;
import io.github.richardmagiday.sysmon.render.Dashboard;
import io.github.richardmagiday.sysmon.terminal.Terminal;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public final class Main {

    static final String USAGE = """
            usage: sysmon [options]

              -i, --interval SECONDS   time between samples (default 1)
              -a, --alert RULE         alert rule, repeatable, e.g. "cpu > 90% for 30s",
                                       "mem > 85%", "disk:/ > 90%", "net.rx > 50MiB/s for 10s"
                  --log FILE           append one CSV row per sample to FILE
                  --once               print one sample and exit (exit status 1 if an alert fires)
                  --json               with --once, print JSON instead of text
                  --top N              processes to show (default 10)
                  --no-color           plain text
              -h, --help               this help
            """;

    record Options(double intervalSeconds, List<Rule> rules, Path log, boolean once, boolean json, int top,
                   boolean color) {
    }

    public static void main(String[] args) throws Exception {
        PrintStream out = new PrintStream(new java.io.FileOutputStream(java.io.FileDescriptor.out), true, StandardCharsets.UTF_8);
        Options options;
        try {
            options = parse(args);
        } catch (IllegalArgumentException e) {
            System.err.println("sysmon: " + e.getMessage());
            System.err.print(USAGE);
            System.exit(2);
            return;
        }
        if (options == null) {
            out.print(USAGE);
            return;
        }
        MetricsSource source = new OshiSource();
        System.exit(options.once() ? once(options, source, out) : live(options, source));
    }

    static Options parse(String[] args) {
        double interval = 1;
        List<Rule> rules = new ArrayList<>();
        Path log = null;
        boolean once = false;
        boolean json = false;
        boolean color = System.getenv("NO_COLOR") == null;
        int top = 10;
        for (int i = 0; i < args.length; i++) {
            String a = args[i];
            switch (a) {
                case "-h", "--help" -> {
                    return null;
                }
                case "-i", "--interval" -> {
                    interval = number(value(args, ++i, a), a);
                    if (interval < 0.2 || interval > 3600) {
                        throw new IllegalArgumentException("interval must be between 0.2 and 3600 seconds");
                    }
                }
                case "-a", "--alert" -> rules.add(Rule.parse(value(args, ++i, a)));
                case "--log" -> log = Path.of(value(args, ++i, a));
                case "--once" -> once = true;
                case "--json" -> json = true;
                case "--top" -> top = (int) number(value(args, ++i, a), a);
                case "--no-color" -> color = false;
                default -> throw new IllegalArgumentException("unknown option " + a);
            }
        }
        if (json && !once) {
            throw new IllegalArgumentException("--json only works with --once");
        }
        return new Options(interval, List.copyOf(rules), log, once, json, Math.max(0, top), color);
    }

    private static String value(String[] args, int i, String option) {
        if (i >= args.length) {
            throw new IllegalArgumentException(option + " needs a value");
        }
        return args[i];
    }

    private static double number(String text, String option) {
        try {
            return Double.parseDouble(text);
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(option + " expects a number, got " + text);
        }
    }

    /** One measurement: two readings an interval apart. Exit status 1 if any alert is firing. */
    static int once(Options options, MetricsSource source, PrintStream out) throws Exception {
        Sampler sampler = new Sampler(options.top());
        sampler.next(source.read());
        Thread.sleep((long) (options.intervalSeconds() * 1000));
        Snapshot snap = sampler.next(source.read()).orElseThrow();
        // Rules with a duration can't have held yet in a single sample, so --once checks the threshold alone.
        List<Rule> firing = options.rules().stream()
                .filter(r -> r.valueIn(snap).isPresent() && r.breachedBy(r.valueIn(snap).getAsDouble()))
                .toList();
        if (options.log() != null) {
            try (CsvLog log = new CsvLog(options.log())) {
                log.write(snap, firing.size());
            }
        }
        if (options.json()) {
            out.println(Json.of(snap, firing));
        } else {
            History history = new History(1);
            history.add(snap);
            boolean color = options.color() && System.console() != null && Terminal.enableAnsi();
            for (String line : new Dashboard(color, ZoneId.systemDefault(), false).render(snap, history, firing,
                    List.of(), Math.min(120, Terminal.size().columns()), 1000)) {
                out.println(line.stripTrailing());
            }
        }
        return firing.isEmpty() ? 0 : 1;
    }

    static int live(Options options, MetricsSource source) throws IOException, InterruptedException {
        boolean color = options.color() && Terminal.enableAnsi();
        Terminal terminal = new Terminal();
        Sampler sampler = new Sampler(options.top());
        History history = new History(120);
        AlertEngine alerts = new AlertEngine(options.rules());
        List<AlertEngine.Event> recent = new ArrayList<>();
        Dashboard dashboard = new Dashboard(color, ZoneId.systemDefault());
        CsvLog log = options.log() == null ? null : new CsvLog(options.log());
        long intervalNanos = (long) (options.intervalSeconds() * 1e9);

        terminal.enter();
        sampler.next(source.read());
        long next = System.nanoTime() + intervalNanos;
        while (true) {
            long wait = next - System.nanoTime();
            if (wait > 0) {
                Thread.sleep(Duration.ofNanos(wait).toMillis());
            }
            next += intervalNanos;
            Snapshot snap = sampler.next(source.read()).orElseThrow();
            history.add(snap);
            for (var event : alerts.evaluate(snap)) {
                recent.add(event);
                if (event.state() == AlertEngine.State.FIRING) {
                    terminal.bell();
                }
            }
            if (recent.size() > 20) {
                recent.subList(0, recent.size() - 20).clear();
            }
            if (log != null) {
                log.write(snap, alerts.firing().size());
            }
            Terminal.Size size = Terminal.size();
            terminal.draw(dashboard.render(snap, history, alerts.firing(), recent, size.columns(), size.rows()));
        }
    }
}
