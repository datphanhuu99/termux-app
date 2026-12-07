package com.termux.app.ssh;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class RemoteMuxWindowTest {
    @Test public void parsesWindowFlagsAndPreservesTabsInNames() {
        List<RemoteMuxWindow> windows = RemoteMuxWindow.parse(
            "login banner\r\n2\twork\tspace\t1\t0\t1\r\n"
                + "4\tbuild\t0\t1\t0\n9\tshell\t0\t0\t0\n"
                + "x\tbad\t1\t0\t0\n8\tbad\t2\t0\t0\n");
        assertEquals(3, windows.size());
        assertEquals(2, windows.get(0).index);
        assertEquals("work\tspace", windows.get(0).name);
        assertTrue(windows.get(0).active);
        assertTrue(windows.get(0).hasAlert);
        assertFalse(windows.get(1).active);
        assertTrue(windows.get(1).hasAlert);
        assertFalse(windows.get(2).hasAlert);
    }

    @Test public void defaultTargetFallsBackOnlyWhenAmuxIsAbsent() {
        String format = "#{window_index}\t#{window_name}\t#{window_active}\t"
            + "#{window_activity_flag}\t#{window_bell_flag}";
        assertEquals("if command -v amux >/dev/null 2>&1; then exec amux list-windows -t '=main:' -F '"
            + format + "'; else exec tmux list-windows -t '=main:' -F '" + format + "'; fi",
            RemoteMuxWindow.listCommand("main", null));
    }

    @Test public void tmuxFallbackUsesTheNameCreatedByTmuxForDottedProfiles() {
        assertEquals("if command -v amux >/dev/null 2>&1; then exec amux select-window -t '=work.prod:2'; "
            + "else exec tmux select-window -t '=work_prod:2'; fi",
            RemoteMuxWindow.selectCommand("work.prod", null, 2));
    }

    @Test public void explicitlyAttachedTmuxUsesItsSessionIdEvenWhenAmuxExists() {
        RemoteMuxSession session = RemoteMuxSession.parse("tmux\t$4\twork\t\t0").get(0);
        assertEquals("exec tmux select-window -t '$4:3'", RemoteMuxWindow.selectCommand("main", session, 3));
    }

    @Test public void quotesLegacyAmuxSessionNames() {
        RemoteMuxSession session = RemoteMuxSession.parse("amux\tteam's work: 2 windows").get(0);
        assertEquals("exec amux select-window -t '=team'\\''s work:7'",
            RemoteMuxWindow.selectCommand("main", session, 7));
    }
}
