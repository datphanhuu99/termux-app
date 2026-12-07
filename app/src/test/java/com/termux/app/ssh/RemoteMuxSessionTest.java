package com.termux.app.ssh;

import org.junit.Test;

import java.util.List;

import static org.junit.Assert.*;

public class RemoteMuxSessionTest {
    @Test public void parsesDottedAmuxSessionNames() {
        List<RemoteMuxSession> sessions = RemoteMuxSession.parse(
            "amux\t$4\twork.prod\t99:12\t0\namux\tlegacy.prod: 2 windows");
        assertEquals(2, sessions.size());
        assertEquals("work.prod", sessions.get(0).name);
        assertEquals("$4", sessions.get(0).target());
        assertEquals("=legacy.prod", sessions.get(1).target());
    }

    @Test public void parsesBothMuxesAndIgnoresUnframedOutput() {
        List<RemoteMuxSession> sessions = RemoteMuxSession.parse(
            "login banner\ntmux\t$4\twork space\t99:12\t12;123;45\n"
                + "amux\tdev: 1 windows (attached)\ntmux\tbad\tname\t99:12\t1\n");
        assertEquals(2, sessions.size());
        assertEquals("work space", sessions.get(0).name);
        assertEquals(123, sessions.get(0).activity);
        assertEquals("dev", sessions.get(1).name);
        assertEquals("amux", sessions.get(1).mux);
        assertEquals("amux attach-session -t '=dev'", sessions.get(1).attach());
        assertFalse(sessions.get(1).canModify());
    }

    @Test public void operationsUseStableTmuxIdAndQuoteNames() {
        RemoteMuxSession session = RemoteMuxSession.parse("tmux\t$1\twork\t345:12\t0").get(0);
        String guard = "tmux if-shell -F -t '$1' '#{==:#{pid}:#{session_created},345:12}' ";
        assertEquals(guard + SshCommandBuilder.shellQuote("attach-session -t '$1'") + " "
            + SshCommandBuilder.shellQuote("display-message -p 'Session is no longer available.'"), session.attach());
        assertEquals(guard + SshCommandBuilder.shellQuote("kill-session -t '$1' ; display-message -p termux-mux-changed"),
            session.close());
        assertEquals(guard + SshCommandBuilder.shellQuote("rename-session -t '$1' -- '-new' ; display-message -p termux-mux-changed"),
            session.rename("-new"));
    }

    @Test public void rejectsInvalidRenamesAndQuotesShellCharacters() {
        assertFalse(RemoteMuxSession.validName("  "));
        assertFalse(RemoteMuxSession.validName("remote:1"));
        assertFalse(RemoteMuxSession.validName("two\nlines"));
        assertTrue(RemoteMuxSession.validName("a'b; $(whoami)"));
        RemoteMuxSession session = RemoteMuxSession.parse("amux\t$5\twork\t123:12\t0").get(0);
        assertTrue(session.rename("a'b; $(whoami)").endsWith(
            SshCommandBuilder.shellQuote("rename-session -t '$5' -- 'a'\\''b; $(whoami)' ; display-message -p termux-mux-changed")));
    }

    @Test public void escapesMuxFormatsInLiteralNames() {
        RemoteMuxSession session = RemoteMuxSession.parse("tmux\t$1\twork\t345:12\t0").get(0);
        assertTrue(session.rename("build #{pid} #(printf wrong) #").endsWith(
            SshCommandBuilder.shellQuote(
                "rename-session -t '$1' -- 'build ##{pid} ##(printf wrong) ##' ; display-message -p termux-mux-changed")));
    }
}
