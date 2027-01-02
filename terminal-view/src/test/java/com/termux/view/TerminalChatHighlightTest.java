package com.termux.view;

import com.termux.terminal.TextStyle;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class TerminalChatHighlightTest {
    private final TerminalChatHighlight highlight = new TerminalChatHighlight();

    @Test
    public void recognizesPromptMarkers() {
        scan("  ❯ Fix this");
        assertTrue(highlight.isPrompt());
        scan("> Fix this");
        assertTrue(highlight.isPrompt());
        scan("> ");
        assertTrue(highlight.isPrompt());
        scan(">> redirect");
        assertFalse(highlight.isPrompt());
        scan("Use > redirect");
        assertFalse(highlight.isPrompt());
    }

    @Test
    public void highlightsTechnicalTokensUsingUtf16Offsets() {
        String row = "😀 Run `git status` on src/Main.java at 192.0.2.1 or 2001:db8::1 via https://example.org.";
        scan(row);
        assertEquals(0, highlight.colorAt(0));
        for (String token : new String[]{"`git status`", "src/Main.java", "192.0.2.1", "2001:db8::1", "https://example.org"}) {
            int start = row.indexOf(token);
            assertEquals(token, TerminalChatHighlight.ACCENT, highlight.colorAt(start));
            assertEquals(token, TerminalChatHighlight.ACCENT, highlight.colorAt(start + token.length() - 1));
            assertEquals(token, 0, highlight.colorAt(start + token.length()));
        }
        scan("$ git status");
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(2));
        scan("  git status");
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(2));
        scan("at 12:34:56");
        assertEquals(0, highlight.colorAt(3));
    }

    @Test
    public void highlightsCommonShellCommands() {
        for (String command : new String[]{"pwd", "ls -la", "cd ..", "cat README"}) {
            scan(command);
            assertEquals(command, TerminalChatHighlight.ACCENT, highlight.colorAt(0));
            assertEquals(command, TerminalChatHighlight.ACCENT, highlight.colorAt(command.length() - 1));
        }
        scan("pwd prints the working directory.");
        assertEquals(0, highlight.colorAt(0));
    }

    @Test
    public void highlightsEntireDirectoryPath() {
        String row = "Open /tmp/cache/ or src/main/ first.";
        scan(row);
        for (String path : new String[]{"/tmp/cache/", "src/main/"}) {
            int start = row.indexOf(path);
            assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(start));
            assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(start + path.length() - 1));
            assertEquals(0, highlight.colorAt(start + path.length()));
        }
    }

    @Test
    public void distinguishesMakeCommandsFromReplyText() {
        scan("make sure the build passes.");
        assertEquals(0, highlight.colorAt(0));
        scan("  make test");
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(2));
        scan("❯ make test");
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(2));
    }

    @Test
    public void highlightsCommandsAfterEitherPromptMarker() {
        for (String marker : new String[]{"  ❯ ", "> "}) {
            scan(marker + "git status");
            assertTrue(highlight.isPrompt());
            assertEquals(0, highlight.colorAt(marker.length() - 1));
            assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(marker.length()));
        }
    }

    @Test
    public void urlHostDoesNotTurnReplyIntoAnError() {
        String row = "Open https://error:8080 and check build.gradle.";
        scan(row);
        assertEquals(0, highlight.colorAt(0));
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(row.indexOf("https://")));
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(row.indexOf("build.gradle")));
    }

    @Test
    public void errorsTakePriorityOverTechnicalTokens() {
        for (String row : new String[]{"Error: /tmp/file", "error: timed out", "tests FAILED", "Traceback (most recent call last):"}) {
            scan(row);
            assertEquals(row, TerminalChatHighlight.ERROR, highlight.colorAt(row.length() - 1));
        }
        scan("❯ Explain Error: output");
        assertEquals(0, highlight.colorAt(0));
        scan("This is a regular reply.");
        assertEquals(0, highlight.colorAt(0));
    }

    @Test
    public void preservesAnsiColorsAndInteractiveStates() {
        assertTrue(TerminalChatHighlight.canTint(TextStyle.COLOR_INDEX_FOREGROUND,
            TextStyle.COLOR_INDEX_FOREGROUND, 0, false));
        assertFalse(TerminalChatHighlight.canTint(4, TextStyle.COLOR_INDEX_FOREGROUND, 0, false));
        assertFalse(TerminalChatHighlight.canTint(0xffe0e0e0, TextStyle.COLOR_INDEX_FOREGROUND, 0, false));
        assertFalse(TerminalChatHighlight.canTint(TextStyle.COLOR_INDEX_FOREGROUND,
            TextStyle.COLOR_INDEX_FOREGROUND, 0, true));
        assertFalse(TerminalChatHighlight.canTint(TextStyle.COLOR_INDEX_FOREGROUND,
            TextStyle.COLOR_INDEX_FOREGROUND, TextStyle.CHARACTER_ATTRIBUTE_INVERSE, false));
        assertTrue(TerminalChatHighlight.canTint(TextStyle.COLOR_INDEX_BACKGROUND,
            TextStyle.COLOR_INDEX_BACKGROUND, 0, false));
        assertFalse(TerminalChatHighlight.canTint(0xff1e1e2e, TextStyle.COLOR_INDEX_BACKGROUND, 0, false));
    }

    @Test
    public void cacheUpdatesAccuratelyWhenRowContentChanges() {
        String first = "Run `git status` on src/Main.java";
        scan(first);
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(first.indexOf("`git status`")));
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(first.indexOf("src/Main.java")));

        // Re-scan identical row (cache hit) must return exact token offsets from 0
        scan(first);
        assertEquals(0, highlight.colorAt(0));
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(first.indexOf("`git status`")));
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(first.indexOf("src/Main.java")));

        // Mutate content (full-screen update) must immediately reflect new classification
        String errorRow = "Error: build failed on src/Main.java";
        scan(errorRow);
        assertEquals(TerminalChatHighlight.ERROR, highlight.colorAt(0));
        assertFalse(highlight.isPrompt());

        String promptRow = "❯ git diff";
        scan(promptRow);
        assertTrue(highlight.isPrompt());
        assertEquals(TerminalChatHighlight.ACCENT, highlight.colorAt(2));
    }

    private void scan(String row) {
        char[] buffer = (row + " ignored Error:").toCharArray();
        highlight.scan(buffer, row.length());
    }
}
