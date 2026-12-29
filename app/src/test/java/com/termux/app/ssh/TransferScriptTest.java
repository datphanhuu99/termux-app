package com.termux.app.ssh;

import static org.junit.Assert.*;
import static org.junit.Assume.assumeTrue;

import com.termux.app.files.ConflictPlan;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;

/** TMX-108: runs the generated script with fake ssh/scp (plain cp) to check copy/move/verify behaviour. */
public class TransferScriptTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private static final SshHost A = new SshHost("A", "u", "host-a", 22, "", "main");
    private static final SshHost B = new SshHost("B", "u", "host-b", 2222, "~/.ssh/b", "main");
    private File src, dst, bin;

    @Before public void setUp() throws IOException {
        assumeTrue(new File("/bin/bash").exists() || new File("/usr/bin/bash").exists());
        src = temp.newFolder("src");
        dst = temp.newFolder("dst");
        bin = temp.newFolder("bin");
        write(new File(bin, "ssh"), "#!/bin/sh\nfor a; do last=$a; done\nexec sh -c \"$last\"\n");
        // find without -printf, like macOS/BSD/busybox
        write(new File(bin, "find"), "#!/bin/sh\nfor a; do [ \"$a\" = -printf ] && { echo 'find: unknown predicate -printf' >&2; exit 1; }; done\n"
            + "PATH=${PATH#*:}; exec find \"$@\"\n");
        write(new File(bin, "scp"), "#!/bin/bash\nargs=(\"$@\")\nn=${#args[@]}\n"
            + "s=${args[n-2]}; d=${args[n-1]}\n"
            + "s=$(printf '%s' \"$s\" | sed -E 's/^[^@\\/ ]+@[^:]*://; s/\\\\(.)/\\1/g')\n"
            + "d=$(printf '%s' \"$d\" | sed -E 's/^[^@\\/ ]+@[^:]*://')\n"
            + "case \"$s$d\" in *bad*) exit 1;; esac\n"
            + "cp -r -- \"$s\" \"$d\" || exit 1\n"
            + "[ -n \"$DT_FAIL\" ] && exit 1\n"
            + "[ -n \"$DT_SHORT\" ] && find \"$d\" -type f -exec truncate -s 1 {} +\nexit 0\n");
    }

    private static void write(File f, String text) throws IOException {
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        assertTrue(f.setExecutable(true));
    }

    private File file(File dir, String rel, String text) throws IOException {
        File f = new File(dir, rel);
        assertTrue(f.getParentFile().isDirectory() || f.getParentFile().mkdirs());
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
        return f;
    }

    private List<ConflictPlan.Item> items(boolean move, ConflictPlan.Choice choice, String... names) {
        List<String> paths = new ArrayList<>();
        java.util.Set<String> dirs = new HashSet<>();
        for (String n : names) {
            paths.add(new File(src, n).getPath());
            if (new File(src, n).isDirectory()) dirs.add(new File(src, n).getPath());
        }
        return ConflictPlan.resolve(paths, dirs, new HashSet<>(Arrays.asList(dst.list())), dst.getPath(), move, choice);
    }

    private int run(SshHost from, SshHost to, List<ConflictPlan.Item> items, boolean move, String... env)
        throws Exception {
        String script = TransferScript.build(from, to, items, dst.getPath(), move);
        ProcessBuilder pb = new ProcessBuilder("bash", "-c", script).redirectErrorStream(true);
        Map<String, String> e = pb.environment();
        e.put("PATH", bin.getPath() + ":" + e.get("PATH"));
        e.put("TMPDIR", temp.newFolder().getPath());
        e.put("PREFIX", temp.newFolder().getPath());
        for (int i = 0; i + 1 < env.length; i += 2) e.put(env[i], env[i + 1]);
        pb.redirectInput(new File("/dev/null"));
        Process p = pb.start();
        p.getInputStream().readAllBytes();
        return p.waitFor();
    }

    @Test public void copiesFilesAndFoldersBetweenHostsKeepingSource() throws Exception {
        file(src, "a.txt", "hello");
        file(src, "dir/b.txt", "world");
        assertEquals(0, run(A, B, items(false, ConflictPlan.Choice.KEEP_BOTH, "a.txt", "dir"), false));
        assertEquals("hello", new String(Files.readAllBytes(new File(dst, "a.txt").toPath())));
        assertTrue(new File(dst, "dir/b.txt").isFile());
        assertTrue(new File(src, "a.txt").exists() && new File(src, "dir/b.txt").exists());
    }

    @Test public void moveRemovesSourceOnlyAfterVerifiedCopy() throws Exception {
        file(src, "a.txt", "hello");
        file(src, "dir/b.txt", "world");
        assertEquals(0, run(A, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "a.txt", "dir"), true));
        assertTrue(new File(dst, "dir/b.txt").isFile());
        assertFalse(new File(src, "a.txt").exists());
        assertFalse(new File(src, "dir").exists());
    }

    @Test public void failureMidwayKeepsFailedSourceAndReportsError() throws Exception {
        file(src, "a.txt", "hello");
        file(src, "bad.txt", "boom");
        assertNotEquals(0, run(A, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "a.txt", "bad.txt"), true));
        assertFalse(new File(src, "a.txt").exists());
        assertTrue(new File(src, "bad.txt").exists());
    }

    @Test public void shortCopyIsCaughtAndSourceKept() throws Exception {
        file(src, "a.txt", "hello world");
        assertNotEquals(0, run(A, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "a.txt"), true, "DT_SHORT", "1"));
        assertTrue(new File(src, "a.txt").exists());
    }

    @Test public void duplicateNameKeepsBothAndOverwriteReplaces() throws Exception {
        file(src, "a.txt", "new");
        file(dst, "a.txt", "old");
        assertEquals(0, run(A, B, items(false, ConflictPlan.Choice.KEEP_BOTH, "a.txt"), false));
        assertEquals("old", new String(Files.readAllBytes(new File(dst, "a.txt").toPath())));
        assertEquals("new", new String(Files.readAllBytes(new File(dst, "a (1).txt").toPath())));
        assertEquals(0, run(A, B, items(false, ConflictPlan.Choice.OVERWRITE, "a.txt"), false));
        assertEquals("new", new String(Files.readAllBytes(new File(dst, "a.txt").toPath())));
    }

    @Test public void phoneToHostAndHostToPhoneMoveWork() throws Exception {
        file(src, "a.txt", "hello");
        assertEquals(0, run(null, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "a.txt"), true));
        assertTrue(new File(dst, "a.txt").isFile());
        assertFalse(new File(src, "a.txt").exists());
        file(src, "d/c.txt", "x");
        assertEquals(0, run(A, null, items(true, ConflictPlan.Choice.KEEP_BOTH, "d"), true));
        assertTrue(new File(dst, "d/c.txt").isFile());
        assertFalse(new File(src, "d").exists());
    }

    @Test public void lostConnectionToOneHostKeepsSource() throws Exception {
        file(src, "a.txt", "hello");
        write(new File(bin, "ssh"), "#!/bin/sh\nexit 255\n");
        assertNotEquals(0, run(A, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "a.txt"), true));
        assertTrue(new File(src, "a.txt").exists());
        assertFalse(new File(dst, "a.txt").exists() && new File(src, "a.txt").length() == 0);
    }

    @Test public void usesEachHostsOwnPortAndKey() {
        String script = TransferScript.build(A, B, Collections.emptyList(), "/d", false);
        assertTrue(script.contains("-p 22") && script.contains("-p 2222") && script.contains(".ssh/b"));
        String upload = TransferScript.build(A, B, Arrays.asList(ConflictPlan.resolve(
            Arrays.asList("/s/x"), Collections.emptySet(), Collections.emptySet(), "/d", false,
            ConflictPlan.Choice.KEEP_BOTH).get(0)), "/d", true);
        assertTrue(upload.lastIndexOf("rm -rf -- ") > upload.indexOf("verify failed"));
    }

    @Test public void verifyNeedsNoFindPrintfAndDetectsRealCopy() throws Exception {
        file(src, "d/x.txt", "abc");
        file(src, "d/sub/y.txt", "defg");
        assertEquals(0, run(A, B, items(true, ConflictPlan.Choice.KEEP_BOTH, "d"), true));
        assertTrue(new File(dst, "d/sub/y.txt").isFile());
        assertFalse(new File(src, "d").exists());
    }

    @Test public void failedOverwriteKeepsTheOldTargetAndLeavesNoTempFile() throws Exception {
        file(src, "a.txt", "new");
        file(dst, "a.txt", "old");
        assertNotEquals(0, run(A, B, items(false, ConflictPlan.Choice.OVERWRITE, "a.txt"), false, "DT_FAIL", "1"));
        assertEquals("old", new String(Files.readAllBytes(new File(dst, "a.txt").toPath())));
        assertFalse(new File(dst, ".a.txt.dterm-part").exists());
    }

    @Test public void shortOverwriteKeepsOldTarget() throws Exception {
        file(src, "a.txt", "new content");
        file(dst, "a.txt", "old");
        assertNotEquals(0, run(A, B, items(true, ConflictPlan.Choice.OVERWRITE, "a.txt"), true, "DT_SHORT", "1"));
        assertEquals("old", new String(Files.readAllBytes(new File(dst, "a.txt").toPath())));
        assertTrue(new File(src, "a.txt").exists());
        assertFalse(new File(dst, ".a.txt.dterm-part").exists());
    }
}
