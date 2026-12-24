package io.github.richardmagiday.sysmon.output;

import io.github.richardmagiday.sysmon.alerts.Rule;
import io.github.richardmagiday.sysmon.metrics.Snapshot;
import java.util.List;
import java.util.Locale;

/** A snapshot as JSON, for scripts. Written by hand to keep the jar free of a JSON library. */
public final class Json {

    private Json() {
    }

    public static String of(Snapshot s, List<Rule> firing) {
        StringBuilder j = new StringBuilder("{");
        field(j, "time", quote(s.at().toString())).append(',');
        field(j, "os", quote(s.os())).append(',');
        field(j, "uptimeSeconds", Long.toString(s.uptime().getSeconds())).append(',');
        field(j, "cpu", num(s.cpu())).append(',');
        StringBuilder cores = new StringBuilder("[");
        for (int i = 0; i < s.cores().length; i++) {
            cores.append(i > 0 ? "," : "").append(num(s.cores()[i]));
        }
        field(j, "cores", cores.append(']').toString()).append(',');
        field(j, "memory", "{\"total\":" + s.memTotal() + ",\"used\":" + s.memUsed() + "}").append(',');
        field(j, "swap", "{\"total\":" + s.swapTotal() + ",\"used\":" + s.swapUsed() + "}").append(',');
        field(j, "network", "{\"rxBytesPerSecond\":" + num(s.rxRate()) + ",\"txBytesPerSecond\":" + num(s.txRate()) + "}").append(',');
        field(j, "loadAverage", Double.isNaN(s.loadAverage()) ? "null" : num(s.loadAverage())).append(',');
        StringBuilder disks = new StringBuilder("[");
        for (int i = 0; i < s.disks().size(); i++) {
            var d = s.disks().get(i);
            disks.append(i > 0 ? "," : "").append("{\"mount\":").append(quote(d.mount()))
                    .append(",\"total\":").append(d.total()).append(",\"used\":").append(d.used()).append('}');
        }
        field(j, "disks", disks.append(']').toString()).append(',');
        field(j, "processCount", Integer.toString(s.processCount())).append(',');
        StringBuilder procs = new StringBuilder("[");
        for (int i = 0; i < s.topProcesses().size(); i++) {
            var p = s.topProcesses().get(i);
            procs.append(i > 0 ? "," : "").append("{\"pid\":").append(p.pid()).append(",\"name\":").append(quote(p.name()))
                    .append(",\"cpu\":").append(num(p.cpu())).append(",\"rssBytes\":")
                    .append(p.rssBytes() < 0 ? "null" : Long.toString(p.rssBytes())).append('}');
        }
        field(j, "topProcesses", procs.append(']').toString()).append(',');
        StringBuilder alerts = new StringBuilder("[");
        for (int i = 0; i < firing.size(); i++) {
            alerts.append(i > 0 ? "," : "").append(quote(firing.get(i).text()));
        }
        field(j, "firingAlerts", alerts.append(']').toString());
        return j.append('}').toString();
    }

    private static StringBuilder field(StringBuilder j, String name, String value) {
        return j.append('"').append(name).append("\":").append(value);
    }

    private static String num(double v) {
        return String.format(Locale.ROOT, "%.4f", v).replaceAll("\\.?0+$", "");
    }

    static String quote(String s) {
        StringBuilder q = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"' -> q.append("\\\"");
                case '\\' -> q.append("\\\\");
                case '\n' -> q.append("\\n");
                case '\r' -> q.append("\\r");
                case '\t' -> q.append("\\t");
                default -> {
                    if (c < 0x20) {
                        q.append(String.format("\\u%04x", (int) c));
                    } else {
                        q.append(c);
                    }
                }
            }
        }
        return q.append('"').toString();
    }
}
