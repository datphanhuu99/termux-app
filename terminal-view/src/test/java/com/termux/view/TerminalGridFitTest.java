package com.termux.view;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TerminalGridFitTest {

    @Test
    public void widthCanLimitTextSize() {
        assertEquals(10, TerminalGridFit.findLargestTextSize(
            800, 1000, 80, 24, 1.0f, 2.0f, 1, 100));
    }

    @Test
    public void heightCanLimitTextSize() {
        assertEquals(20, TerminalGridFit.findLargestTextSize(
            2000, 960, 80, 24, 1.0f, 2.0f, 1, 100));
    }

    @Test
    public void resultIsClamped() {
        assertEquals(8, TerminalGridFit.findLargestTextSize(
            1, 1, 80, 24, 1.0f, 2.0f, 8, 64));
        assertEquals(64, TerminalGridFit.findLargestTextSize(
            10000, 10000, 80, 24, 1.0f, 2.0f, 8, 64));
    }
}
