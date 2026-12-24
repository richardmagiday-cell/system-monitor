package io.github.richardmagiday.sysmon.render;

import java.time.Duration;
import java.util.Locale;

/** Human-readable numbers: IEC byte units (1 KiB = 1024 B), rates, percentages and uptimes. */
public final class Format {

    private static final String[] UNITS = {"B", "KiB", "MiB", "GiB", "TiB", "PiB"};

    private Format() {
    }

    public static String bytes(double bytes) {
        if (bytes < 0 || Double.isNaN(bytes)) {
            return "?";
        }
        int unit = 0;
        while (bytes >= 1024 && unit < UNITS.length - 1) {
            bytes /= 1024;
            unit++;
        }
        if (unit == 0) {
            return String.format(Locale.ROOT, "%.0f B", bytes);
        }
        return String.format(Locale.ROOT, bytes >= 100 ? "%.0f %s" : bytes >= 10 ? "%.1f %s" : "%.2f %s", bytes, UNITS[unit]);
    }

    public static String rate(double bytesPerSecond) {
        return bytes(bytesPerSecond) + "/s";
    }

    public static String percent(double fraction) {
        return String.format(Locale.ROOT, "%5.1f%%", fraction * 100);
    }

    public static String uptime(Duration d) {
        long days = d.toDays();
        long hours = d.toHoursPart();
        long minutes = d.toMinutesPart();
        if (days > 0) {
            return String.format(Locale.ROOT, "%dd %dh %02dm", days, hours, minutes);
        }
        return String.format(Locale.ROOT, "%dh %02dm", hours, minutes);
    }

    /** Pads or cuts {@code s} to exactly {@code width} visible characters. */
    public static String fit(String s, int width) {
        if (width <= 0) {
            return "";
        }
        if (s.length() > width) {
            return width == 1 ? "…" : s.substring(0, width - 1) + "…";
        }
        return s + " ".repeat(width - s.length());
    }
}
