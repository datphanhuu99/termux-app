package com.termux.app.display;

import org.junit.Test;
import static org.junit.Assert.*;
import static com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences.parseCastMode;

public class DesktopLayoutTest {
    @Test public void splitAndEdges() {
        DesktopLayout layout = new DesktopLayout(200, 1000, 600, true);
        assertEquals(DesktopLayout.SIDEBAR, layout.paneAt(0, 0));
        assertEquals(DesktopLayout.PANE_LEFT, layout.paneAt(200, 0));
        assertEquals(DesktopLayout.PANE_RIGHT, layout.paneAt(600, 599));
        assertEquals(DesktopLayout.NONE, layout.paneAt(1000, 0));
        assertEquals(DesktopLayout.NONE, layout.paneAt(-1, 0));
        assertEquals(DesktopLayout.NONE, layout.paneAt(0, 600));
        assertArrayEquals(new float[]{600, 0, 1000, 600}, layout.paneBounds(DesktopLayout.PANE_RIGHT), 0);
    }
    @Test public void singlePane() {
        DesktopLayout layout = new DesktopLayout(200, 1000, 600, false);
        assertEquals(DesktopLayout.PANE_LEFT, layout.paneAt(999, 599));
        assertArrayEquals(new float[]{200, 0, 1000, 600}, layout.paneBounds(DesktopLayout.PANE_LEFT), 0);
    }
    @Test public void castModeDefaultsToDesktop() {
        assertEquals("desktop", parseCastMode(null));
        assertEquals("desktop", parseCastMode("unknown"));
        assertEquals("terminal", parseCastMode("terminal"));
    }
}
