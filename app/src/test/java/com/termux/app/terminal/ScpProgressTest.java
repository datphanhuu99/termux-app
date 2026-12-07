package com.termux.app.terminal;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ScpProgressTest {
    @Test public void readsOnlyTheMostRecentScpMeter() {
        assertEquals(37, ScpProgress.readPercent(
            "previous file            100%  256KB  500.0KB/s   00:00\n"
                + "archive 50%.tar           37%   60MB    2.1MB/s   00:30 ETA\n"));
        assertEquals(100, ScpProgress.readPercent("image.iso    100%  12GB  2.0MB/s  03:12"));
    }

    @Test public void ignoresNonProgressLinesAndInvalidPercentages() {
        assertEquals(-1, ScpProgress.readPercent("remote warning: disk is 99% full"));
        assertEquals(-1, ScpProgress.readPercent("file         101%  10KB  5.0KB/s   00:10 ETA"));
        assertEquals(0, ScpProgress.readPercent("file           0%    0     0.0KB/s - stalled -"));
    }
}
