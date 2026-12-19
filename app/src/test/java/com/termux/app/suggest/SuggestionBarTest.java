package com.termux.app.suggest;

import android.view.View;
import org.junit.Test;
import static org.junit.Assert.assertEquals;

public class SuggestionBarTest {
    @Test public void hiddenBarKeepsItsRowWhileEnabled() {
        // INVISIBLE keeps the terminal height stable; GONE only when disabled or on the home screen.
        assertEquals(View.INVISIBLE, SuggestionBar.hiddenVisibility(true, false));
        assertEquals(View.GONE, SuggestionBar.hiddenVisibility(false, false));
        assertEquals(View.GONE, SuggestionBar.hiddenVisibility(true, true));
    }

    @Test public void noPromptMarkerMeansNoSuggestions() {
        assertEquals(null, CommandSuggester.typedPrefix("[sudo] password for dat: "));
        assertEquals("git st", CommandSuggester.typedPrefix("~/repo $ git st"));
    }
}
