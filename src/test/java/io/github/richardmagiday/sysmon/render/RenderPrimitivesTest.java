package io.github.richardmagiday.sysmon.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RenderPrimitivesTest {

    @ParameterizedTest
    @CsvSource({"0,0 B", "1023,1023 B", "1024,1.00 KiB", "1536,1.50 KiB", "10240,10.0 KiB",
                "1048576,1.00 MiB", "16000000000,14.9 GiB", "1099511627776,1.00 TiB", "-1,?"})
    void bytes(double in, String expected) {
        assertEquals(expected, Format.bytes(in));
    }

    @Test
    void otherFormats() {
        assertEquals("2.00 MiB/s", Format.rate(2 * 1024 * 1024));
        assertEquals(" 42.5%", Format.percent(0.425));
        assertEquals("3h 07m", Format.uptime(Duration.ofMinutes(187)));
        assertEquals("2d 1h 00m", Format.uptime(Duration.ofHours(49)));
        assertEquals("abc  ", Format.fit("abc", 5));
        assertEquals("abcd…", Format.fit("abcdefgh", 5));
        assertEquals("", Format.fit("abc", 0));
    }

    @Test
    void barsUseEighths() {
        assertEquals("··········", Bars.bar(0, 10));
        assertEquals("██████████", Bars.bar(1, 10));
        assertEquals("█████·····", Bars.bar(0.5, 10));
        assertEquals("██▌·······", Bars.bar(0.25, 10));
        assertEquals("▏···", Bars.bar(1.0 / 32, 4));
        assertEquals("████", Bars.bar(7, 4), "clamped");
        assertEquals("····", Bars.bar(Double.NaN, 4));
        for (int i = 0; i <= 100; i++) {
            assertEquals(13, Bars.bar(i / 100.0, 13).length(), "always exactly the width");
        }
    }

    @Test
    void sparklines() {
        assertEquals("▁▃▅█", Sparkline.of(new double[] {0, 1, 2, 3.5}, 4, 3.5));
        assertEquals("  ▁█", Sparkline.of(new double[] {0, 10}, 4, 0), "left-padded, auto-scaled");
        assertEquals("▆█", Sparkline.of(new double[] {0, 5, 7, 10}, 2, 10), "keeps the newest values");
        assertEquals("▁▁▁", Sparkline.of(new double[] {0, 0, 0}, 3, 0));
    }
}
