package io.github.richardmagiday.sysmon.metrics;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.CentralProcessor.TickType;
import oshi.hardware.GlobalMemory;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.hardware.NetworkIF;
import oshi.software.os.OSFileStore;
import oshi.software.os.OSProcess;
import oshi.software.os.OperatingSystem;

/** Reads real counters through OSHI, which wraps the native APIs of Windows, Linux and macOS. */
public final class OshiSource implements MetricsSource {

    private final HardwareAbstractionLayer hardware;
    private final OperatingSystem os;
    private boolean usingProcessHandles;
    private final CentralProcessor cpu;
    private final String osName;

    public OshiSource() {
        SystemInfo info = new SystemInfo();
        hardware = info.getHardware();
        os = info.getOperatingSystem();
        cpu = hardware.getProcessor();
        osName = os.toString();
    }

    @Override
    public RawSample read() {
        long[][] ticks = cpu.getProcessorCpuLoadTicks();
        long[] busy = new long[ticks.length];
        long[] total = new long[ticks.length];
        for (int i = 0; i < ticks.length; i++) {
            long all = 0;
            for (long t : ticks[i]) {
                all += t;
            }
            long idle = ticks[i][TickType.IDLE.getIndex()] + ticks[i][TickType.IOWAIT.getIndex()];
            busy[i] = all - idle;
            total[i] = all;
        }

        GlobalMemory memory = hardware.getMemory();
        long rx = 0;
        long tx = 0;
        for (NetworkIF net : hardware.getNetworkIFs()) {
            if (net.queryNetworkInterface() != null && isLoopback(net)) {
                continue;
            }
            rx += net.getBytesRecv();
            tx += net.getBytesSent();
        }

        Map<String, RawSample.DiskUsage> disks = new LinkedHashMap<>();
        for (OSFileStore store : os.getFileSystem().getFileStores(true)) {
            if (store.getTotalSpace() > 0) {
                disks.putIfAbsent(store.getMount(),
                        new RawSample.DiskUsage(store.getMount(), store.getTotalSpace(), store.getUsableSpace()));
            }
        }

        List<RawSample.ProcessTimes> processes = readProcesses();

        double load = cpu.getSystemLoadAverage(1)[0];
        return new RawSample(Instant.now(), busy, total, memory.getTotal(), memory.getAvailable(),
                memory.getVirtualMemory().getSwapTotal(), memory.getVirtualMemory().getSwapUsed(), rx, tx,
                List.copyOf(disks.values()), processes, os.getSystemUptime(), load < 0 ? Double.NaN : load, osName);
    }

    /**
     * OSHI reads Windows process data from the Process performance counters. On a
     * machine where that counter set is damaged (OSHI then fails with "Missing
     * performance counter value"; {@code lodctr /R} as administrator usually
     * repairs it), fall back to the JDK's ProcessHandle API. It gives CPU time
     * but no memory figure, so RSS is reported as unknown (-1).
     */
    private List<RawSample.ProcessTimes> readProcesses() {
        if (!usingProcessHandles) {
            try {
                List<RawSample.ProcessTimes> processes = new ArrayList<>();
                for (OSProcess p : os.getProcesses()) {
                    processes.add(new RawSample.ProcessTimes(p.getProcessID(), p.getName(),
                            p.getKernelTime() + p.getUserTime(), p.getResidentMemory(), p.getStartTime()));
                }
                return processes;
            } catch (RuntimeException e) {
                usingProcessHandles = true;
            }
        }
        return ProcessHandle.allProcesses().map(OshiSource::fromHandle).toList();
    }

    static RawSample.ProcessTimes fromHandle(ProcessHandle handle) {
        ProcessHandle.Info info = handle.info();
        String name = info.command().map(c -> Path.of(c).getFileName().toString()).orElse("pid " + handle.pid());
        long cpuMillis = info.totalCpuDuration().map(Duration::toMillis).orElse(0L);
        long start = info.startInstant().map(Instant::toEpochMilli).orElse(0L);
        return new RawSample.ProcessTimes((int) handle.pid(), name, cpuMillis, -1, start);
    }

    /** True when process data comes from ProcessHandle (no memory figures) instead of OSHI. */
    public boolean usingProcessHandles() {
        return usingProcessHandles;
    }

    private static boolean isLoopback(NetworkIF net) {
        try {
            return net.queryNetworkInterface().isLoopback();
        } catch (java.net.SocketException e) {
            return false;
        }
    }
}
