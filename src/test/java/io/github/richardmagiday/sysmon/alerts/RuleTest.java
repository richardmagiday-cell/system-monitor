package io.github.richardmagiday.sysmon.alerts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class RuleTest {

    @Test
    void percentagesBecomeFractions() {
        Rule r = Rule.parse("cpu > 90% for 30s");
        assertEquals(Rule.Metric.CPU, r.metric());
        assertEquals(Rule.Op.GT, r.op());
        assertEquals(0.9, r.threshold(), 1e-12);
        assertEquals(Duration.ofSeconds(30), r.holdFor());
        assertNull(r.mount());
    }

    @Test
    void ratesUseDecimalOrBinaryUnits() {
        assertEquals(50.0 * 1024 * 1024, Rule.parse("net.rx > 50MiB/s").threshold());
        assertEquals(50e6, Rule.parse("net.rx > 50 MB/s").threshold());
        assertEquals(2048, Rule.parse("tx >= 2KiB").threshold());
        assertEquals(Rule.Metric.NET_TX, Rule.parse("tx >= 2KiB").metric());
    }

    @Test
    void diskWithMountAndOtherForms() {
        Rule disk = Rule.parse("disk:/home >= 85.5%");
        assertEquals("/home", disk.mount());
        assertEquals(0.855, disk.threshold(), 1e-12);
        assertEquals("C:\\", Rule.parse("disk:C:\\ > 90%").mount());
        assertEquals(Duration.ofMinutes(2), Rule.parse("MEM > 80% FOR 2m").holdFor());
        assertEquals(Duration.ofMillis(1500), Rule.parse("core<=10% for 1.5s").holdFor());
        assertEquals(4.0, Rule.parse("load > 4").threshold());
        assertEquals(Rule.Op.LT, Rule.parse("swap < 5%").op());
    }

    @ParameterizedTest
    @ValueSource(strings = {"cpu 90%", "cpu > ninety", "gpu > 50%", "cpu > 90", "cpu > 150%", "net.rx > 5",
                            "net.rx > 5 parsecs", "load > 4%", "cpu:/ > 50%", "cpu > 90% for ever", ""})
    void rejectsMalformedRules(String text) {
        var e = assertThrows(IllegalArgumentException.class, () -> Rule.parse(text));
        assertTrue(e.getMessage().length() > 10, "message explains the problem: " + e.getMessage());
    }

    @Test
    void errorMessagesAreSpecific() {
        assertEquals("cpu is a percentage: write e.g. 90%",
                assertThrows(IllegalArgumentException.class, () -> Rule.parse("cpu > 90")).getMessage());
        assertTrue(assertThrows(IllegalArgumentException.class, () -> Rule.parse("gpu > 5%")).getMessage()
                .startsWith("unknown metric \"gpu\""));
    }
}
