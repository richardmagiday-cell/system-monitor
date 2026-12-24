package io.github.richardmagiday.sysmon.output;

import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Locale;

/** Appends one row per sample, writing the header only when the file is new. */
public final class CsvLog implements AutoCloseable {

    public static final String HEADER = "time,cpu,mem_used_bytes,mem_total_bytes,swap_used_bytes,rx_bytes_per_s,"
            + "tx_bytes_per_s,load_1m,firing_alerts";

    private final BufferedWriter out;

    public CsvLog(Path file) throws IOException {
        boolean fresh = !Files.exists(file) || Files.size(file) == 0;
        out = Files.newBufferedWriter(file, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (fresh) {
            out.write(HEADER + "\n");
        }
    }

    public void write(Snapshot s, int firingAlerts) throws IOException {
        out.write(String.format(Locale.ROOT, "%s,%.4f,%d,%d,%d,%.0f,%.0f,%s,%d%n", s.at(), s.cpu(), s.memUsed(),
                s.memTotal(), s.swapUsed(), s.rxRate(), s.txRate(),
                Double.isNaN(s.loadAverage()) ? "" : String.format(Locale.ROOT, "%.2f", s.loadAverage()), firingAlerts));
        out.flush();
    }

    @Override
    public void close() throws IOException {
        out.close();
    }
}
