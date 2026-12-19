package com.termux.app.display;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static com.termux.app.display.DesktopKeys.Action.*;

public class DesktopKeysTest {
    @Test public void mapsDesktopShortcutsAndPreservesTerminalKeys() {
        assertEquals(NEXT_SESSION, DesktopKeys.map(61, true, false, false, true));
        assertEquals(PREV_SESSION, DesktopKeys.map(61, true, false, true, false));
        assertEquals(FOCUS_PANE_1, DesktopKeys.map(8, false, true, false, true));
        assertEquals(FOCUS_PANE_2, DesktopKeys.map(9, false, true, false, true));
        assertEquals(COPY, DesktopKeys.map(31, true, false, false, false));
        assertEquals(CUT, DesktopKeys.map(52, true, false, false, false));
        assertEquals(PASTE, DesktopKeys.map(50, true, false, false, false));
        assertEquals(DELETE, DesktopKeys.map(112, false, false, false, false));
        assertEquals(UP_DIR, DesktopKeys.map(67, false, false, false, false));
        assertEquals(RENAME, DesktopKeys.map(132, false, false, false, false));
        assertEquals(OPEN, DesktopKeys.map(66, false, false, false, false));
        assertEquals(SELECT_NEXT, DesktopKeys.map(20, false, false, false, false));
        assertEquals(SELECT_PREV, DesktopKeys.map(19, false, false, false, false));
        assertEquals(NONE, DesktopKeys.map(31, true, false, false, true));
        assertEquals(NONE, DesktopKeys.map(29, false, false, false, false));
    }

    @Test public void softKeyboardEventsAreRecognised() {
        // KeyCharacterMap.VIRTUAL_KEYBOARD device and KeyEvent.FLAG_SOFT_KEYBOARD.
        assertTrue(DesktopKeys.isSoftKeyboardEvent(-1, 0));
        assertTrue(DesktopKeys.isSoftKeyboardEvent(5, 0x2));
        assertFalse(DesktopKeys.isSoftKeyboardEvent(5, 0));
        assertFalse(DesktopKeys.isSoftKeyboardEvent(0, 0x8));
    }
}
