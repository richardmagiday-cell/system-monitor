package io.github.richardmagiday.sysmon.render;

/** One-row charts from block heights ▁▂▃▄▅▆▇█. The newest value is on the right. */
public final class Sparkline {

    private static final char[] LEVELS = {'▁', '▂', '▃', '▄', '▅', '▆', '▇', '█'};

    private Sparkline() {
    }

    /**
     * @param values oldest first
     * @param width  columns; with fewer values than columns the line is left-padded with spaces
     * @param max    value drawn as a full block; pass 0 to scale to the largest value shown
     */
    public static String of(double[] values, int width, double max) {
        if (width <= 0) {
            return "";
        }
        int start = Math.max(0, values.length - width);
        double top = max;
        if (top <= 0) {
            for (int i = start; i < values.length; i++) {
                top = Math.max(top, values[i]);
            }
        }
        StringBuilder out = new StringBuilder(" ".repeat(Math.max(0, width - (values.length - start))));
        for (int i = start; i < values.length; i++) {
            double f = top <= 0 ? 0 : Math.max(0, Math.min(1, values[i] / top));
            out.append(LEVELS[(int) Math.round(f * (LEVELS.length - 1))]);
        }
        return out.toString();
    }
}
