package io.github.richardmagiday.sysmon.render;

/** Horizontal bars drawn with eighth-width block characters, so a 20-column bar has 160 steps. */
public final class Bars {

    private static final char[] EIGHTHS = {' ', '▏', '▎', '▍', '▌', '▋', '▊', '▉'};
    private static final char FULL = '█';
    private static final char EMPTY = '·';

    private Bars() {
    }

    public static String bar(double fraction, int width) {
        if (width <= 0) {
            return "";
        }
        double f = Double.isNaN(fraction) ? 0 : Math.max(0, Math.min(1, fraction));
        int eighths = (int) Math.round(f * width * 8);
        int full = eighths / 8;
        int rest = eighths % 8;
        StringBuilder out = new StringBuilder(width);
        out.append(String.valueOf(FULL).repeat(full));
        if (full < width) {
            out.append(rest == 0 ? EMPTY : EIGHTHS[rest]);
            out.append(String.valueOf(EMPTY).repeat(width - full - 1));
        }
        return out.toString();
    }
}
