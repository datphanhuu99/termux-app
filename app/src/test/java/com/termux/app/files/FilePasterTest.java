package com.termux.app.files;

import static org.junit.Assert.*;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** TMX-108: each paste/clipboard event on the same machine, driven through a fake browser host. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class FilePasterTest {
    public static class Host extends AppCompatActivity {
        @Override protected void onCreate(Bundle b) { setTheme(R.style.Theme_TermuxApp_ExtraKeys); super.onCreate(b); }
    }

    private final List<String> scripts = new ArrayList<>();
    private final List<String> transfers = new ArrayList<>();
    private final List<String> toasts = new ArrayList<>();
    private boolean listFails;
    private Activity activity;
    private FileBackend backend;
    private String path = "/data/here";
    private Set<String> names = new HashSet<>();
    private int exitCode = 0;
    private int reloads;
    private String listOutput = "/data/here/sub\0";
    private FilePaster paster;

    @Before public void setUp() {
        activity = Robolectric.buildActivity(Host.class).setup().get();
        backend = new FileBackend(activity);
        FileClipboard.clear();
        paster = new FilePaster(new FilePaster.Host() {
            @Override public Activity activity() { return activity; }
            @Override public FileBackend backend() { return backend; }
            @Override public String path() { return path; }
            @Override public Set<String> currentNames() { return names; }
            @Override public void exec(String script, Consumer<FileBackend.Result> always, Consumer<FileBackend.Result> done) {
                scripts.add(script);
                FileBackend.Result r = script.startsWith("unset CDPATH")
                    ? new FileBackend.Result(listFails ? 1 : 0, listFails ? "" : listOutput) : new FileBackend.Result(exitCode, "");
                if (always != null) always.accept(r);
                done.accept(r);
            }
            @Override public void reload() { reloads++; }
            @Override public void updateBar() {}
            @Override public boolean transfer(String script, com.termux.app.ssh.SshHost target, String dest,
                                              FileClipboard.Clip clip) {
                transfers.add(script);
                return true;
            }
            @Override public void toast(String message) { toasts.add(message); }
        });
    }

    @After public void tearDown() { FileClipboard.clear(); }

    private FileClipboard.Clip clip(boolean move, String... paths) {
        FileClipboard.Clip c = new FileClipboard.Clip(backend, Arrays.asList(paths), move);
        FileClipboard.set(c);
        return c;
    }

    @Test public void copySucceedsAndClearsClipboard() {
        clip(false, "/data/a.txt");
        paster.paste(path);
        assertEquals(1, scripts.size());
        assertTrue(scripts.get(0).contains("cp -r -- '/data/a.txt' '/data/here/a.txt'"));
        assertNull("a finished paste on the same machine empties the clipboard", FileClipboard.get());
        assertEquals(1, reloads);
    }

    @Test public void moveSucceedsAndClearsClipboard() {
        clip(true, "/data/a.txt");
        paster.paste(path);
        assertTrue(scripts.get(0).contains("mv -- "));
        assertNull(FileClipboard.get());
    }

    @Test public void failedMoveKeepsClipboardSoItCanBeRetried() {
        clip(true, "/data/a.txt");
        exitCode = 1;
        paster.paste(path);
        assertNotNull(FileClipboard.get());
    }

    @Test public void duplicateNameAsksAndCancelDoesNothing() {
        clip(false, "/data/a.txt");
        names.add("a.txt");
        paster.paste(path);
        assertTrue(scripts.isEmpty());
        AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
        assertNotNull(dialog);
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).performClick();
        assertTrue(scripts.isEmpty());
        assertNotNull(FileClipboard.get());
    }

    @Test public void duplicateNameKeepBothNumbersTheCopy() {
        clip(false, "/data/a.txt");
        names.add("a.txt");
        paster.paste(path);
        ShadowAlertDialog.getLatestAlertDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertTrue(scripts.get(0), scripts.get(0).contains("'/data/here/a (1).txt'"));
    }

    @Test public void pasteIntoSubfolderListsItFirstAndTargetsIt() {
        clip(false, "/data/a.txt");
        paster.paste("/data/here/sub");
        assertEquals(2, scripts.size());
        assertTrue(scripts.get(0).contains("/data/here/sub"));
        assertTrue(scripts.get(1).contains("'/data/here/sub/a.txt'"));
    }

    @Test public void removingItemsLeavesTheRestAndLastRemovalClears() {
        FileClipboard.Clip c = clip(false, "/data/a", "/data/b");
        c.remove("/data/a");
        assertEquals(Collections.singletonList("/data/b"), FileClipboard.get().paths);
        c.remove("/data/b");
        assertNull(FileClipboard.get());
    }

    @Test public void clipboardSurvivesSwitchingMachineAndOtherFileOperations() {
        FileClipboard.Clip c = clip(false, "/data/a");
        backend = new FileBackend(activity) { @Override public String key() { return "other"; } };
        path = "/other/home";
        assertNotNull("clip stays when the browser moves to another machine/folder", FileClipboard.get());
        assertSame(c, FileClipboard.get());
    }

    @Test public void secondCopyReplacesTheClipInsteadOfAccumulating() {
        clip(false, "/data/a");
        clip(false, "/data/b");
        assertEquals(Collections.singletonList("/data/b"), FileClipboard.get().paths);
    }

    private FileClipboard.Clip remoteClip(boolean move, String... paths) {
        com.termux.app.ssh.SshHost h = new com.termux.app.ssh.SshHost("A", "u", "host-a", 22, "", "main");
        FileClipboard.Clip c = new FileClipboard.Clip(new com.termux.app.ssh.RemoteFileBackend(activity, h),
            Arrays.asList(paths), move);
        FileClipboard.set(c);
        return c;
    }

    @Test public void startingATransferKeepsTheClipUntilItReportsSuccess() {
        FileClipboard.Clip c = remoteClip(true, "/srv/a.txt");
        paster.paste(path);
        assertEquals(1, transfers.size());
        assertSame("clip survives until the session exits 0", c, FileClipboard.get());
    }

    @Test public void downloadCopyPastesIntoTheBrowsedFolderLikeMove() {
        remoteClip(false, "/srv/a.txt");
        paster.paste(path);
        assertTrue(scripts.isEmpty());
        assertEquals(1, transfers.size());
        assertTrue(transfers.get(0), transfers.get(0).contains("'/data/here/.a.txt.dterm-part'"));
    }

    @Test public void pastingIntoSubfolderSaysWhere() {
        clip(false, "/data/a.txt");
        paster.paste("/data/here/sub");
        assertEquals(Collections.singletonList(activity.getString(R.string.files_pasted_into, "sub")), toasts);
    }

    @Test public void failedFolderListingIsReportedNotSilent() {
        clip(false, "/data/a.txt");
        listFails = true;
        paster.paste("/data/here/sub");
        assertEquals(1, toasts.size());
        assertEquals(1, scripts.size());
    }

    @Test public void barSaysOneItemNotOneItems() {
        FileClipboard.Clip c = clip(false, "/data/a.txt");
        FileClipboardBar bar = new FileClipboardBar(activity, () -> {}, () -> {}, () -> {});
        bar.update(c, true);
        android.widget.TextView label = (android.widget.TextView) bar.getChildAt(0);
        assertTrue(label.getText().toString(), label.getText().toString().contains("1 item ·"));
    }
}
