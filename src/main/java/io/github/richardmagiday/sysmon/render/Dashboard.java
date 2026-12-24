package io.github.richardmagiday.sysmon.render;

import io.github.richardmagiday.sysmon.alerts.AlertEngine;
import io.github.richardmagiday.sysmon.alerts.Rule;
import io.github.richardmagiday.sysmon.metrics.History;
import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lays out one screen of the dashboard as plain lines, optionally with ANSI
 * colour. It does no I/O, so tests can check the layout at any terminal size.
 * Colours only repeat what the text already says: every bar has its
 * percentage beside it.
 */
public final class Dashboard {

    static final String RESET = "\u001b[0m";
    static final String BOLD = "\u001b[1m";
    static final String DIM = "\u001b[2m";
    static final String CYAN = "\u001b[36m";
    static final String YELLOW = "\u001b[33m";
    static final String RED = "\u001b[31m";
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int LABEL = 6;

    private final boolean color;
    private final ZoneId zone;
    private final boolean live;

    /** @param live true for the full-screen view (adds the quit hint); false for one-off output */
    public Dashboard(boolean color, ZoneId zone, boolean live) {
        this.color = color;
        this.zone = zone;
        this.live = live;
    }

    public Dashboard(boolean color, ZoneId zone) {
        this(color, zone, true);
    }

    public List<String> render(Snapshot s, History history, List<Rule> firing, List<AlertEngine.Event> recent,
                               int width, int height) {
        width = Math.max(40, width);
        List<String> lines = new ArrayList<>();
        String load = Double.isNaN(s.loadAverage()) ? "" : String.format(Locale.ROOT, "  ·  load %.2f", s.loadAverage());
        lines.add(style(BOLD, Format.fit(" sysmon  ·  " + s.os() + "  ·  up " + Format.uptime(s.uptime()) + load
                + "  ·  " + CLOCK.format(s.at().atZone(zone)), width)));
        lines.add("");

        // Sparklines only make sense live. Their width depends on the terminal alone, so the layout doesn't shift.
        int sparkWidth = live ? Math.min(30, Math.max(0, (width - 40) / 2)) : 0;
        // Leave room after the bar for "16.6 GiB / 31.9 GiB" (about 24 characters), and don't let bars sprawl.
        int barWidth = Math.max(10, Math.min(50, width - LABEL - 9 - (sparkWidth > 0 ? sparkWidth + 2 : 0) - 25));

        lines.add(meter("CPU", s.cpu(), barWidth, sparkWidth > 0 ? Sparkline.of(history.cpu.toArray(), sparkWidth, 1) : "", width));
        lines.addAll(cores(s.cores(), width));
        lines.add(meter("MEM", s.memFraction(), barWidth, Format.bytes(s.memUsed()) + " / " + Format.bytes(s.memTotal()), width));
        if (s.swapTotal() > 0) {
            lines.add(meter("SWAP", s.swapFraction(), barWidth,
                    Format.bytes(s.swapUsed()) + " / " + Format.bytes(s.swapTotal()), width));
        }
        int netSpark = live ? Math.max(0, Math.min(20, (width - LABEL - 34) / 2)) : 0;
        lines.add(Format.fit(String.format(Locale.ROOT, " %-" + (LABEL - 1) + "s↓ %-12s %s   ↑ %-12s %s", "NET",
                Format.rate(s.rxRate()), Sparkline.of(history.rx.toArray(), netSpark, 0),
                Format.rate(s.txRate()), Sparkline.of(history.tx.toArray(), netSpark, 0)), width));

        lines.add("");
        lines.add(style(BOLD, Format.fit(" DISKS", width)));
        int mountWidth = Math.min(24, Math.max(6, width / 5));
        int diskBar = Math.max(10, width - mountWidth - 40);
        for (Snapshot.Disk d : s.disks()) {
            String pct = Format.percent(d.usedFraction());
            String text = "   " + Format.fit(d.mount(), mountWidth) + " " + Bars.bar(d.usedFraction(), diskBar) + " " + pct
                    + "  " + Format.bytes(d.used()) + " / " + Format.bytes(d.total());
            lines.add(colourByLevel(Format.fit(text, width), d.usedFraction()));
        }

        List<String> alertLines = alerts(firing, recent, width);
        int reserved = lines.size() + 3 + alertLines.size() + 2;
        int processRows = Math.max(0, Math.min(s.topProcesses().size(), height - reserved));
        lines.add("");
        int nameWidth = Math.max(10, width - 32);
        lines.add(style(BOLD, Format.fit(String.format(Locale.ROOT, " PROCESSES (%d)", s.processCount()), width)));
        lines.add(style(DIM, Format.fit(String.format(Locale.ROOT, "   %7s  %-" + nameWidth + "s %6s %9s", "PID", "NAME",
                "CPU", "MEM"), width)));
        for (Snapshot.Proc p : s.topProcesses().subList(0, processRows)) {
            lines.add(Format.fit(String.format(Locale.ROOT, "   %7d  %-" + nameWidth + "s %6s %9s", p.pid(),
                    Format.fit(p.name(), nameWidth), Format.percent(p.cpu()).strip(),
                    p.rssBytes() < 0 ? "—" : Format.bytes(p.rssBytes())), width));
        }
        lines.addAll(alertLines);
        if (live) {
            lines.add("");
            lines.add(style(DIM, Format.fit(" Ctrl+C to quit", width)));
        }
        return lines.size() > height ? lines.subList(0, Math.max(1, height)) : lines;
    }

    private String meter(String label, double fraction, int barWidth, String extra, int width) {
        String text = " " + Format.fit(label, LABEL - 1) + Bars.bar(fraction, barWidth) + " " + Format.percent(fraction)
                + (extra.isEmpty() ? "" : "  " + extra);
        return colourByLevel(Format.fit(text, width), fraction);
    }

    /** Per-core mini bars, as many to a row as fit. */
    private List<String> cores(double[] cores, int width) {
        List<String> rows = new ArrayList<>();
        int cell = 14;  // "  12 ▇▇▇▇ 100%"
        int perRow = Math.max(1, (width - LABEL) / cell);
        StringBuilder row = new StringBuilder(" ".repeat(LABEL));
        for (int i = 0; i < cores.length; i++) {
            row.append(String.format(Locale.ROOT, "%3d %s %3.0f%% ", i, Bars.bar(cores[i], 4), cores[i] * 100));
            if ((i + 1) % perRow == 0 || i == cores.length - 1) {
                rows.add(style(DIM, Format.fit(row.toString(), width)));
                row = new StringBuilder(" ".repeat(LABEL));
            }
        }
        return rows;
    }

    private List<String> alerts(List<Rule> firing, List<AlertEngine.Event> recent, int width) {
        List<String> lines = new ArrayList<>();
        if (firing.isEmpty() && recent.isEmpty()) {
            return lines;
        }
        lines.add("");
        lines.add(style(BOLD, Format.fit(" ALERTS", width)));
        for (Rule r : firing) {
            lines.add(style(RED, Format.fit("   ● FIRING   " + r.text(), width)));
        }
        for (AlertEngine.Event e : recent.subList(Math.max(0, recent.size() - 3), recent.size())) {
            lines.add(style(DIM, Format.fit("   " + CLOCK.format(e.at().atZone(zone)) + "  "
                    + e.state().name().toLowerCase(Locale.ROOT) + "  " + e.rule().text(), width)));
        }
        return lines;
    }

    private String colourByLevel(String text, double fraction) {
        if (fraction >= 0.9) {
            return style(RED, text);
        }
        if (fraction >= 0.7) {
            return style(YELLOW, text);
        }
        return style(CYAN, text);
    }

    private String style(String code, String text) {
        return color && !text.isEmpty() ? code + text + RESET : text;
    }

    /** Length as seen on screen, ignoring ANSI escape sequences. */
    public static int visibleLength(String line) {
        return line.replaceAll("\u001b\\[[0-9;?]*[A-Za-z]", "").length();
    }
}
