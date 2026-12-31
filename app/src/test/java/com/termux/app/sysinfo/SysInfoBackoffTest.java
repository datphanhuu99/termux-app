package com.termux.app.sysinfo;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class SysInfoBackoffTest {
    @Test public void doublesFromTenSecondsAndCapsAtFiveMinutes() {
        SysInfoBackoff b = new SysInfoBackoff();
        assertEquals(10_000, b.nextDelayMs());
        assertEquals(20_000, b.nextDelayMs());
        assertEquals(40_000, b.nextDelayMs());
        long last = 0;
        for (int i = 0; i < 10; i++) last = b.nextDelayMs();
        assertEquals(300_000, last);
    }

    @Test public void resetGoesBackToTenSeconds() {
        SysInfoBackoff b = new SysInfoBackoff();
        b.nextDelayMs();
        b.nextDelayMs();
        b.reset();
        assertEquals(10_000, b.nextDelayMs());
    }
}
