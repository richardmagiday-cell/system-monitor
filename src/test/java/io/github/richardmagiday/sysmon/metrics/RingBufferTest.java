package io.github.richardmagiday.sysmon.metrics;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class RingBufferTest {

    @Test
    void keepsTheNewestValuesInOrder() {
        RingBuffer r = new RingBuffer(3);
        r.add(1);
        r.add(2);
        assertArrayEquals(new double[] {1, 2}, r.toArray());
        r.add(3);
        r.add(4);
        r.add(5);
        assertArrayEquals(new double[] {3, 4, 5}, r.toArray());
        assertEquals(3, r.size());
        assertEquals(5, r.max());
        assertThrows(IllegalArgumentException.class, () -> new RingBuffer(0));
    }
}
