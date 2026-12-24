package io.github.richardmagiday.sysmon.metrics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** Reads this machine for real, so it also checks OSHI works on every CI operating system. */
class OshiSourceTest {

    @Test
    void readsPlausibleValuesFromThisMachine() throws Exception {
        OshiSource source = new OshiSource();
        Sampler sampler = new Sampler(5);
        sampler.next(source.read());
        Thread.sleep(500);
        Snapshot snap = sampler.next(source.read()).orElseThrow();

        assertTrue(snap.cores().length >= 1);
        assertTrue(snap.cpu() >= 0 && snap.cpu() <= 1);
        assertTrue(snap.memTotal() > 0 && snap.memUsed() > 0 && snap.memUsed() <= snap.memTotal());
        assertTrue(snap.rxRate() >= 0 && snap.txRate() >= 0);
        assertFalse(snap.disks().isEmpty(), "at least one local file system");
        assertTrue(snap.processCount() > 1);
        assertFalse(snap.topProcesses().isEmpty());
        assertTrue(snap.uptime().getSeconds() > 0);
        assertFalse(snap.os().isBlank());
    }

    @Test
    void processHandleFallbackDescribesThisJvm() {
        var me = OshiSource.fromHandle(ProcessHandle.current());
        assertTrue(me.pid() > 0);
        assertTrue(me.name().toLowerCase().startsWith("java"), me.name());
        assertTrue(me.startTime() > 0);
        assertTrue(me.rssBytes() < 0, "memory is unknown in this mode");
    }
}
