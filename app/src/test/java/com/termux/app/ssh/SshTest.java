package com.termux.app.ssh;

import static org.junit.Assert.*;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class SshTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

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
        // TMX-104: no reconnect while the app is in the background; wait on the wake FIFO instead.
        assertTrue(s.contains("[ -e \"$sdir/paused\" ] && continue"));
        assertTrue(s.contains("read -r _ < \"$wake\""));
        assertFalse(s.toLowerCase().contains("sshpass"));
    }

    @Test
    public void recognizesSavedHostConnectScriptAsManaged() {
        assertTrue(SshLauncher.isManagedSshScript(SshCommandBuilder.connectScript(host())));
        assertFalse(SshLauncher.isManagedSshScript("exec bash -l"));
    }

    @Test
    public void setupKeyGeneratesInstallsAndVerifies() {
        String s = SshCommandBuilder.setupKeyScript(host());
        assertTrue(s.contains("ssh-keygen -t ed25519 -N \"\""));
        assertTrue(s.contains("dterm@"));
        assertTrue(s.contains("authorized_keys"));
        assertTrue(s.contains("BatchMode=yes"));
    }

    @Test
    public void fingerprintOfMalformedKeyIsNull() {
        assertEquals(null, SshKeyInfo.fingerprint("ssh-ed25519"));
        assertTrue(SshKeyInfo.fingerprint("ssh-ed25519 AAAA c").startsWith("SHA256:"));
    }

    @Test
    public void installKeyUsesPublicKey() {
        String s = SshCommandBuilder.installKeyScript(host());
        assertTrue(s.contains("~/'.ssh/id_ed25519.pub'"));
        assertTrue(s.contains("authorized_keys"));
    }
    @Test
    public void connectionUsesKeysEvenIfUserConfigEnablesPasswords() {
        String script = SshCommandBuilder.connectScript(host());
        assertTrue(script.contains("PreferredAuthentications=publickey"));
        assertTrue(script.contains("PasswordAuthentication=no"));
        assertTrue(script.contains("KbdInteractiveAuthentication=no"));
    }

    @Test
    public void failedAmuxCanFallBackToTmux() {
        String remote = SshCommandBuilder.remoteAttachCommand("main");
        assertFalse(remote.contains("exec amux"));
        assertFalse(remote.contains("elif command -v tmux"));
    }

    @Test
    public void reconnectCanBeCancelledAndDelayIsBounded() {
        String script = SshCommandBuilder.connectScript(host());
        assertTrue(script.contains("trap 'exit 130' INT"));
        assertTrue(script.contains("[ \"$delay\" -gt 30 ] && delay=30"));
    }

    private String runBash(String script) throws Exception {
        Process process = new ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start();
        process.getOutputStream().close();
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int count;
        while ((count = process.getInputStream().read(buffer)) != -1) output.write(buffer, 0, count);
        process.waitFor();
        return output.toString("UTF-8");
    }

    @Test
    public void networkErrorsRetryButSuccessfulDetachStops() throws Exception {
        String output = runBash("attempt=0; ssh() { attempt=$((attempt+1)); echo attempt:$attempt; "
            + "[ $attempt -ge 3 ] && return 0; return 255; }; sleep() { echo delay:$1; }; "
            + SshCommandBuilder.connectScript(host()));
        assertTrue(output, output.contains("attempt:3"));
        assertTrue(output, output.contains("delay:2"));
        assertTrue(output, output.contains("delay:4"));
        assertFalse(output, output.contains("attempt:4"));
    }

    @Test
    public void authenticationFailuresHaveBoundedRetries() throws Exception {
        String output = runBash("ssh() { return 255; }; sleep() { echo delay:$1; }; "
            + SshCommandBuilder.connectScript(host()));
        assertTrue(output, output.contains("too many failed attempts"));
        assertTrue(output, output.contains("delay:30"));
        assertFalse(output, output.contains("delay:32"));
    }

    @Test
    public void remoteFallsBackAfterAmuxFailureButNotSuccessfulDetach() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory(
            new java.io.File(".").toPath(), ".ssh-test-").toAbsolutePath();
        java.nio.file.Path amux = dir.resolve("amux");
        java.nio.file.Path tmux = dir.resolve("tmux");
        try {
            java.nio.file.Files.write(tmux, "#!/bin/sh\necho tmux-attached\n".getBytes("UTF-8"));
            tmux.toFile().setExecutable(true);
            java.nio.file.Files.write(amux, "#!/bin/sh\nexit 1\n".getBytes("UTF-8"));
            amux.toFile().setExecutable(true);
            String setup = "export SHELL=/bin/bash; export PATH="
                + SshCommandBuilder.shellQuote(dir.toString()) + "; ";
            // Isolate the attach logic from the test machine's login profile and PATH changes.
            String command = SshCommandBuilder.remoteAttachCommand("main").replace(" -lc ", " -c ");
            String failed = runBash(setup + command);
            assertTrue(failed, failed.contains("tmux-attached"));
            java.nio.file.Files.write(amux, "#!/bin/sh\necho amux-detached\n".getBytes("UTF-8"));
            String detached = runBash(setup + command);
            assertTrue(detached, detached.contains("amux-detached"));
            assertFalse(detached, detached.contains("tmux-attached"));
            java.nio.file.Files.delete(amux);
            String missing = runBash(setup + command);
            assertTrue(missing, missing.contains("tmux-attached"));
        } finally {
            java.nio.file.Files.deleteIfExists(amux);
            java.nio.file.Files.deleteIfExists(tmux);
            java.nio.file.Files.deleteIfExists(dir);
        }
    }

    @Test
    public void browserUploadPreservesLiteralPathsAndSavedConnection() {
        SshHost ipv6 = new SshHost("", "dat", "2001:db8::1", 2222, "~/.ssh/id_ed25519", "");
        String script = RemoteFileBackend.uploadScript(ipv6,
            Arrays.asList("/local/a:b", "/local/it's here"), "/remote/it's here/");
        assertTrue(script, script.contains("scp -s -r "));
        assertTrue(script, script.contains("-P 2222"));
        assertTrue(script, script.contains("-i ~/'.ssh/id_ed25519'"));
        assertTrue(script, script.contains("-- '/local/a:b' '/local/it'\\''s here'"));
        assertTrue(script, script.contains("'dat@[2001:db8::1]:/remote/it'\\''s here/'"));
        assertTrue(script, script.contains("exit \"$status\""));
    }

    @Test
    public void browserUploadWithEmptyDirectoryUsesRelativeDestination() {
        String script = RemoteFileBackend.uploadScript(host(), Arrays.asList("/local/file"), "");
        assertTrue(script, script.contains("'dat@192.168.1.10:./'"));
    }

    @Test
    public void downloadUsesBracketedIpv6BeforeTheRemotePath() {
        SshHost ipv6 = new SshHost("", "dat", "2001:db8::1", 2222, "", "");
        String remote = "'dat@[2001:db8::1]:/remote/file'";
        assertTrue(RemoteFileBackend.downloadScript(ipv6, Arrays.asList("/remote/file"), "/local")
            .contains(remote));
        assertTrue(SshCommandBuilder.downloadScript(ipv6, "/remote/file", "/local").contains(remote));
        assertTrue(SshCommandBuilder.sftpScript(ipv6, "/local").contains("'dat@[2001:db8::1]'"));
    }

    @Test
    public void downloadScriptEscapesScpGlobCharacters() {
        String script = SshCommandBuilder.downloadScript(host(), "/remote/photo[1]*?.jpg", "/local");
        assertTrue(script, script.contains("'dat@192.168.1.10:/remote/photo\\[1\\]\\*\\?.jpg'"));
    }

    @Test
    public void downloadScriptOnlyMarksSuccessfulSourcesComplete() throws Exception {
        File stage = temp.newFolder("download stage");
        String script = "ssh() { :; }\n"
            + "scp() { printf data > \"${@: -1}file\"; [[ $* != *:bad* ]] || return 17; }\n"
            + RemoteFileBackend.downloadScript(host(), Arrays.asList("good", "bad"), stage.getAbsolutePath());
        Process process = new ProcessBuilder("bash", "-c", script).redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output;
        try (java.util.Scanner scanner = new java.util.Scanner(process.getInputStream(), StandardCharsets.UTF_8.name())) {
            output = scanner.useDelimiter("\\A").next();
        }
        assertEquals(17, process.waitFor());
        assertTrue(output, output.contains("download failed (exit 17)"));
        assertTrue(new File(stage, "complete-0/file").isFile());
        assertTrue(new File(stage, "partial-1/file").isFile());
        assertFalse(new File(stage, "complete-1").exists());
    }

    @Test
    public void browserUploadFailureRemainsVisibleAndReturnsScpStatus() throws Exception {
        String script = "scp() { echo 'Permission denied' >&2; return 17; }\n"
            + RemoteFileBackend.uploadScript(host(), Arrays.asList("/local/file"), "/remote")
            + "echo 'unexpected success'\n";
        Process process = new ProcessBuilder("bash", "-c", script)
            .redirectErrorStream(true).start();
        process.getOutputStream().close();
        String output;
        try (java.util.Scanner scanner = new java.util.Scanner(process.getInputStream(), "UTF-8")) {
            output = scanner.useDelimiter("\\A").next();
        }
        assertEquals(17, process.waitFor());
        assertTrue(output, output.contains("Permission denied"));
        assertTrue(output, output.contains("upload failed (exit 17)"));
        assertFalse(output, output.contains("unexpected success"));
    }

    @Test
    public void transferScriptsUseScpPortAndQuotePaths() {
        String get = SshCommandBuilder.downloadScript(host(), "~/my dir/a'b; rm -rf /", "/local");
        assertTrue(get, get.contains("scp -r "));
        assertTrue(get, get.contains(" -P 2222"));
        assertFalse(get, get.contains(" -p 2222"));
        assertTrue(get, get.contains("src='dat@192.168.1.10:~/my dir/a'\\''b; rm -rf /'"));

        String put = SshCommandBuilder.uploadScript(host(), "/data/x/.cache/ssh-upload/1/f.txt", "~/in", true);
        assertTrue(put, put.contains("dst='dat@192.168.1.10:~/in/'"));
        assertFalse(put, put.contains("rm -rf"));
        assertTrue(put, put.contains("rm -f -- \"$src\"; rmdir -- \"$(dirname -- \"$src\")\" 2>/dev/null || true"));
        assertFalse(SshCommandBuilder.uploadScript(host(), "/x/f", "", false).contains("rm -"));
        assertFalse(SshCommandBuilder.uploadScript(host(), "/x/f", "", false).contains("rmdir"));

        assertTrue(SshCommandBuilder.sftpScript(host(), "/local").contains("sftp "));
    }


    @Test
    public void customSessionNameValidatedAndUsedInScript() {
        assertTrue(SshHost.isValidSessionName("proj-1.dev_x"));
        for (String bad : new String[]{"", "-x", "a b", "a;rm", "a'b", "$(id)", null}) {
            assertFalse(String.valueOf(bad), SshHost.isValidSessionName(bad));
        }
        SshHost custom = host().withSession("work");
        assertEquals("work", custom.sessionName);
        assertEquals(host().host, custom.host);
        assertTrue(SshCommandBuilder.connectScript(custom).contains("amux new -A -s work"));
        assertTrue(SshCommandBuilder.connectScript(custom).contains("tmux new -A -s work"));
    }

    @Test
    public void customSessionScriptResolvesToSavedHost() {
        String script = SshCommandBuilder.connectScript(host().withSession("work"));
        assertEquals("work", SshCommandBuilder.connectedSession(host(), script));
        assertEquals("main", SshCommandBuilder.connectedSession(host(), SshCommandBuilder.connectScript(host())));
        SshHost other = new SshHost("", "dat", "10.0.0.2", 22, "", "main");
        assertNull(SshCommandBuilder.connectedSession(other, script));
        SshHost found = SshLauncher.findSessionHost(null, Arrays.asList(other, host()));
        assertNull(found);
    }
}
