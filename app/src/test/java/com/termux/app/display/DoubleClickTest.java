package com.termux.app.display;

import org.junit.Test;
import static org.junit.Assert.*;

public class DoubleClickTest {
    @Test public void detectsSameItemWithinThresholdAndResets() {
        DoubleClick clicks = new DoubleClick();
        assertFalse(clicks.onClick("a", 100));
        assertTrue(clicks.onClick("a", 500));
        assertFalse(clicks.onClick("a", 501));
        assertFalse(clicks.onClick("b", 502));
        assertFalse(clicks.onClick("b", 903));
        assertTrue(clicks.onClick("b", 904));
    }
}
