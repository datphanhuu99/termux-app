package com.termux.app.suggest;

import org.junit.Test;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class SuggestionBarTest {
    @Test public void overlayHidesWhenCursorRowIsUnderIt() {
        // 40px lines, 400px terminal (10 rows), 60px bar covers rows 8 and 9.
        assertFalse(SuggestionBar.coversCursor(0, 40, 400, 60));
        assertFalse(SuggestionBar.coversCursor(7, 40, 400, 60));
        assertTrue(SuggestionBar.coversCursor(8, 40, 400, 60));
        assertTrue(SuggestionBar.coversCursor(9, 40, 400, 60));
        // Unmeasured view: stay hidden.
        assertTrue(SuggestionBar.coversCursor(0, 0, 400, 60));
        assertTrue(SuggestionBar.coversCursor(0, 40, 0, 60));
    }

    @Test public void noPromptMarkerMeansNoSuggestions() {
        assertEquals(null, CommandSuggester.typedPrefix("[sudo] password for dat: "));
        assertEquals("git st", CommandSuggester.typedPrefix("~/repo $ git st"));
    }
}
