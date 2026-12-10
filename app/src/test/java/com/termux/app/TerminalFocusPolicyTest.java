package com.termux.app;

import org.junit.Assert;
import org.junit.Test;

public class TerminalFocusPolicyTest {

    @Test
    public void restoresFocusWhenTerminalVisibleAndUnfocused() {
        Assert.assertTrue(TermuxActivity.shouldRestoreTerminalFocus(false, false, true, false, false));
    }

    @Test
    public void leavesFocusAloneInOtherStates() {
        Assert.assertFalse(TermuxActivity.shouldRestoreTerminalFocus(true, false, true, false, false));
        Assert.assertFalse(TermuxActivity.shouldRestoreTerminalFocus(false, true, true, false, false));
        Assert.assertFalse(TermuxActivity.shouldRestoreTerminalFocus(false, false, false, false, false));
        Assert.assertFalse(TermuxActivity.shouldRestoreTerminalFocus(false, false, true, true, false));
        Assert.assertFalse(TermuxActivity.shouldRestoreTerminalFocus(false, false, true, false, true));
    }
}
