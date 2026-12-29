package de.legoshi.parkourcalc.core.route;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SweepTimeTest {

    @Test
    public void readsHoursMinutesAndSeconds() {
        assertEquals(21600, SweepTime.parse("6h"));
        assertEquals(5400, SweepTime.parse("1h30m"));
        assertEquals(5400, SweepTime.parse(" 1.5 H "));
        assertEquals(5400, SweepTime.parse("90 min"));
        assertEquals(300, SweepTime.parse("300"));
        assertEquals(-1, SweepTime.parse("soon"));
        assertEquals(-1, SweepTime.parse(""));
    }

    @Test
    public void whatItWritesItReads() {
        for (int seconds : new int[]{0, 5, 60, 300, 3661, 7200, 86400}) assertEquals(seconds, SweepTime.parse(SweepTime.format(seconds)));
        assertEquals("1h 30m", SweepTime.format(5400));
    }
}
