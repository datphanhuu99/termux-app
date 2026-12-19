package com.termux.app.display;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;
import com.termux.app.files.FileBackend;
import com.termux.app.files.FileClipboard;
import com.termux.app.ssh.SshHost;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.view.TerminalView;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class DesktopShellKeyTest {
    @After public void cleanup() { FileClipboard.clear(); }
    private static View find(View v, String text) {
        if (v instanceof TextView && text.contentEquals(((TextView) v).getText())) return v;
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) {
            View result = find(((ViewGroup) v).getChildAt(i), text); if (result != null) return result;
        }
        return null;
    }
    @Test public void fileCopyFocusAndSessionShortcuts() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TermuxAppSharedPreferences.build(activity).setCastDesktopSplit(true);
        final int[] session = {0};
        DesktopHost host = new DesktopHost() {
            public List<String> getSessionTitles() { return Arrays.asList("one", "two"); }
            public int getCurrentSessionIndex() { return session[0]; }
            public void selectSession(int index) { session[0] = index; }
            public List<SshHost> getSshHosts() { return Collections.emptyList(); }
            public void onDesktopItemPlaceholder(String what) {}
        };
        TerminalView terminal = new TerminalView(activity, null);
        DesktopShellView shell = new DesktopShellView(activity, terminal, host, null);
        activity.setContentView(shell);
        FileBackend backend = new FileBackend(activity) {
            @Override public Result run(String script) { return new Result(0, "/home\0f\t1\t0\tfile.txt\0"); }
        };
        DesktopFilePane pane = new DesktopFilePane(activity, backend, null);
        ViewGroup main = (ViewGroup) ((ViewGroup) terminal.getParent()).getParent();
        FrameLayout right = (FrameLayout) main.getChildAt(2);
        right.addView(pane);
        for (int i = 0; i < 500 && find(pane, "  file.txt") == null; i++) {
            Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle();
        }
        assertNotNull(find(pane, "  file.txt"));
        shell.focusPane(DesktopLayout.PANE_RIGHT);
        pane.selectNext();
        assertTrue(shell.onDesktopKey(31, true, false, false));
        assertEquals(Collections.singletonList("/home/file.txt"), FileClipboard.get().paths);
        assertTrue(shell.onDesktopKey(8, false, true, false));
        assertEquals(DesktopLayout.PANE_LEFT, shell.getFocusedPane());
        assertTrue(shell.onDesktopKey(61, true, false, false));
        assertEquals(1, session[0]);
        int width = View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY);
        int height = View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY);
        shell.measure(width, height);
        shell.layout(0, 0, 1000, 600);
        shell.showMenu(0, 0, Collections.singletonList("Menu"), Collections.singletonList(() -> {}));
        shell.measure(width, height);
        shell.layout(0, 0, 1000, 600);
        assertTrue(shell.clickAt(950, 550));
        assertEquals(DesktopLayout.PANE_RIGHT, shell.getFocusedPane());
        TermuxAppSharedPreferences.build(activity).setCastDesktopSplit(false);
    }

    @Test public void splitKeepsFilePaneAndPhoneInputRefocusesTerminal() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        TermuxAppSharedPreferences.build(activity).setCastDesktopSplit(false);
        DesktopHost host = new DesktopHost() {
            public List<String> getSessionTitles() { return Collections.singletonList("one"); }
            public int getCurrentSessionIndex() { return 0; }
            public void selectSession(int index) {}
            public List<SshHost> getSshHosts() { return Collections.emptyList(); }
            public void onDesktopItemPlaceholder(String what) {}
        };
        TerminalView terminal = new TerminalView(activity, null);
        DesktopShellView shell = new DesktopShellView(activity, terminal, host, null);
        activity.setContentView(shell);
        FrameLayout left = (FrameLayout) terminal.getParent();
        ViewGroup main = (ViewGroup) left.getParent();
        FrameLayout right = (FrameLayout) main.getChildAt(2);
        View pane = new View(activity);
        left.removeAllViews();
        left.addView(pane);
        // Split ON moves the file pane right instead of dropping it.
        View split = find(shell, activity.getString(com.termux.R.string.desktop_split_view));
        assertNotNull(split);
        split.performClick();
        assertSame(left, terminal.getParent());
        assertSame(right, pane.getParent());
        // Split OFF with the right pane focused keeps that pane visible on the left.
        shell.focusPane(DesktopLayout.PANE_RIGHT);
        find(shell, activity.getString(com.termux.R.string.desktop_split_view)).performClick();
        assertSame(left, pane.getParent());
        assertFalse(shell.isTerminalFocused());
        // Typing on the phone brings the terminal back.
        shell.focusTerminal();
        assertTrue(shell.isTerminalFocused());
        assertSame(left, terminal.getParent());
        shell.release();
        TermuxAppSharedPreferences.build(activity).setCastDesktopSplit(false);
    }
}
