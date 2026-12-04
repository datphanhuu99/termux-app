package com.termux.app.suggest;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class CommandSuggesterTest {
    @Test public void parsesZshAndBash() {
        assertEquals("ls -la", CommandSuggester.clean(": 1700000000:0;ls -la"));
        assertEquals("git status", CommandSuggester.clean("git status"));
        assertNull(CommandSuggester.clean("   "));
        assertNull(CommandSuggester.clean("echo a \\"));
    }

    @Test public void prefixAfterPrompt() {
        assertEquals("git st", CommandSuggester.typedPrefix("user@host:~$ git st"));
        assertEquals("ls", CommandSuggester.typedPrefix("~/src ❯ ls"));
        assertEquals("", CommandSuggester.typedPrefix("~ $ "));
        assertEquals("", CommandSuggester.typedPrefix("user@host:~$"));
        assertNull(CommandSuggester.typedPrefix("compiling foo.c"));
    }

    @Test public void prefixMatchesByRecency() {
        CommandSuggester s = new CommandSuggester();
        s.load("git status\ngit push\nls\ngit status\n");
        List<String> r = s.suggest("git", Collections.emptyList(), 3);
        assertEquals(Arrays.asList("git status", "git push"), r);
    }

    @Test public void emptyPrefixUsesFrequencyAndPins() {
        CommandSuggester s = new CommandSuggester();
        s.load("ls\nls\nls\npwd\ncd ..\n");
        List<String> r = s.suggest("", Collections.singletonList("htop"), 3);
        assertEquals("htop", r.get(0));
        assertEquals("ls", r.get(1));
        assertEquals(3, r.size());
    }

    @Test public void skipsExactMatch() {
        CommandSuggester s = new CommandSuggester();
        s.load("ls\nls -la\n");
        assertEquals(Collections.singletonList("ls -la"), s.suggest("ls", Collections.emptyList(), 3));
    }
}
