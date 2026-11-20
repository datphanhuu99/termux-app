package com.termux.view;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class ImeTextBufferTest {
    @Test
    public void vietnameseToneChangesRewriteOnlyChangedSuffix() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        assertEquals("a", buffer.update("a"));
        assertEquals("\u007fă", buffer.update("ă"));
        assertEquals("\u007fắ", buffer.update("ắ"));
        assertEquals(" ", buffer.update("ắ "));
        assertEquals("", buffer.update("ắ ")); // finish composing must not duplicate the word
    }

    @Test
    public void replacementInsideWordPreservesThePrefix() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        buffer.update("tieng");
        assertEquals("\u007f\u007f\u007fếng", buffer.update("tiếng"));
    }

    @Test
    public void deletionDoesNotReplayRemainingText() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        buffer.update("Việt");
        assertEquals("\u007f", buffer.update("Việ"));
        assertEquals("\u007f\u007f\u007f", buffer.update(""));
    }

    @Test
    public void combiningToneMarksAreSentAsSingleVietnameseLetter() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        assertEquals("ấ", buffer.update("a\u0302\u0301"));
        assertEquals("", buffer.update("ấ"));
    }

    @Test
    public void supplementaryCharactersUseOneBackspaceNotTwoUtf16Units() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        buffer.update("x😀");
        assertEquals("\u007f😃", buffer.update("x😃"));
        assertEquals("\u007f", buffer.update("x"));
    }

    @Test
    public void resetNeverDeletesThePreviousCommandOrSession() {
        ImeTextBuffer buffer = new ImeTextBuffer();
        buffer.update("previous command");
        buffer.reset();
        assertEquals("mới", buffer.update("mới"));
    }
}
