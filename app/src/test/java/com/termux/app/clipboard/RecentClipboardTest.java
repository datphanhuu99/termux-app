package com.termux.app.clipboard;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

public class RecentClipboardTest {
    @Test
    public void retainsTenMostRecentDistinctNonEmptyCopies() {
        RecentClipboard history = new RecentClipboard();
        for (int i = 0; i < 12; i++) history.record("copy " + i);
        history.record("copy 4");
        history.record("");
        history.record(null);

        List<String> expected = Arrays.asList("copy 4", "copy 11", "copy 10", "copy 9", "copy 8",
            "copy 7", "copy 6", "copy 5", "copy 3", "copy 2");
        List<String> snapshot = history.snapshot();
        assertEquals(expected, snapshot);
        history.record("new copy");
        assertEquals(expected, snapshot);
        assertEquals("new copy", history.snapshot().get(0));
    }

    @org.junit.Test public void clipboardWriteIsVerifiedByReadBack() {
        org.junit.Assert.assertTrue(RecentClipboard.landed("abc", "abc", true));
        org.junit.Assert.assertFalse(RecentClipboard.landed("abc", null, true));
        org.junit.Assert.assertFalse(RecentClipboard.landed("abc", "old", true));
        // Not focused: cannot read back, assume it landed.
        org.junit.Assert.assertTrue(RecentClipboard.landed("abc", null, false));
    }
}
