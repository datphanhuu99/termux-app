package com.termux.app.suggest;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class SuggestionBarTest {
    @Test public void overlayMovesAboveCursorLine() {
        // 40px lines, 400px terminal (10 rows), 60px bar normally covers rows 8 and 9.
        assertEquals(Integer.valueOf(0), SuggestionBar.overlayOffset(0, 40, 400, 60));
        assertEquals(Integer.valueOf(0), SuggestionBar.overlayOffset(7, 40, 400, 60));
        // Cursor on row 9 (top 360): bar bottom moves to 360, i.e. 40px up.
        assertEquals(Integer.valueOf(-40), SuggestionBar.overlayOffset(9, 40, 400, 60));
        assertEquals(Integer.valueOf(-80), SuggestionBar.overlayOffset(8, 40, 400, 60));
        // 120px terminal: bar fits above row 2 (top 80 >= 60) but not above row 1 (top 40).
        assertEquals(Integer.valueOf(-40), SuggestionBar.overlayOffset(2, 40, 120, 60));
        assertNull(SuggestionBar.overlayOffset(1, 40, 120, 60));
        // Unmeasured view or cursor scrolled out: stay hidden.
        assertNull(SuggestionBar.overlayOffset(0, 0, 400, 60));
        assertNull(SuggestionBar.overlayOffset(0, 40, 0, 60));
        assertNull(SuggestionBar.overlayOffset(-1, 40, 400, 60));
        assertNull(SuggestionBar.overlayOffset(10, 40, 400, 60));
    }

    @Test public void noPromptMarkerMeansNoSuggestions() {
        assertEquals(null, CommandSuggester.typedPrefix("[sudo] password for dat: "));
        assertEquals("git st", CommandSuggester.typedPrefix("~/repo $ git st"));
    }
}
