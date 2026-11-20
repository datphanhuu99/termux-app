package com.termux.app.ssh;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class SshTest {

    private static SshHost host() {
        return new SshHost("dev box", "dat", "192.168.1.10", 2222, "~/.ssh/id_ed25519", "main");
    }

    @Test
    public void validHost() {
        assertTrue(host().validate().toString(), host().isValid());
    }

    @Test
    public void rejectsShellInjectionAndBadPort() {
        assertFalse(new SshHost("", "dat", "h; rm -rf /", 22, "", "main").isValid());
        assertFalse(new SshHost("", "-oProxyCommand=x", "h", 22, "", "main").isValid());
        assertFalse(new SshHost("", "dat", "-oProxyCommand=x", 22, "", "main").isValid());
        assertFalse(new SshHost("", "dat", "h", 0, "", "main").isValid());
        assertFalse(new SshHost("", "dat", "h", 70000, "", "main").isValid());
        assertFalse(new SshHost("", "dat", "h", 22, "$(id)", "main").isValid());
        assertFalse(new SshHost("", "dat", "h", 22, "", "a b").isValid());
    }

    @Test
    public void defaultSessionIsMain() {
        assertEquals("main", new SshHost("", "u", "h", 22, "", " ").sessionName);
    }

    @Test
    public void codecRoundTripSkipsInvalid() {
        SshHost bad = new SshHost("", "u", "bad host", 22, "", "main");
        String enc = SshHostCodec.encode(Arrays.asList(host(), bad));
        List<SshHost> dec = SshHostCodec.decode(enc);
        assertEquals(1, dec.size());
        assertEquals(host(), dec.get(0));
        assertTrue(SshHostCodec.decode("garbage\nx\ty").isEmpty());
        assertTrue(SshHostCodec.decode(null).isEmpty());
    }

    @Test
    public void noPasswordStored() {
        String enc = SshHostCodec.encode(Arrays.asList(host()));
        assertEquals(6, enc.split("\t", -1).length);
    }

    @Test
    public void shellQuote() {
        assertEquals("'a'\\''b'", SshCommandBuilder.shellQuote("a'b"));
    }

    @Test
    public void connectScriptAttachesAmuxFallbackTmuxAndReconnects() {
        String s = SshCommandBuilder.connectScript(host());
        assertTrue(s.contains("amux new -A -s main"));
        assertTrue(s.contains("tmux new -A -s main"));
        assertTrue(s.contains("-p 2222"));
        assertTrue(s.contains("-i ~/'.ssh/id_ed25519'"));
        assertTrue(s.contains("'dat@192.168.1.10'"));
        assertTrue(s.contains("ServerAliveInterval"));
        assertTrue(s.contains("-ne 255 ] && break"));
        assertFalse(s.toLowerCase().contains("sshpass"));
    }

    @Test
    public void installKeyUsesPublicKey() {
        String s = SshCommandBuilder.installKeyScript(host());
        assertTrue(s.contains("~/'.ssh/id_ed25519.pub'"));
        assertTrue(s.contains("authorized_keys"));
    }
}
