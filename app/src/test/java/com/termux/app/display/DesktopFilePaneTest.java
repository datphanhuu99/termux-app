package com.termux.app.display;

import android.app.Activity;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import com.termux.app.files.FileBackend;
import com.termux.app.files.FileClipboard;
import com.termux.app.files.FileCommands;
import java.util.ArrayList;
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
public class DesktopFilePaneTest {
    private static class Fake extends FileBackend {
        final List<String> scripts = java.util.Collections.synchronizedList(new ArrayList<>());
        Fake(Activity activity) { super(activity); }
        @Override public Result run(String script) {
            scripts.add(script);
            if (script.startsWith("unset")) return new Result(0, "/home\0d\t0\t0\tfolder\0f\t2048\t0\tfile.txt\0");
            return new Result(0, "");
        }
    }
    @After public void cleanup() { FileClipboard.clear(); }
    private static View find(View view, String text) {
        if (view instanceof TextView && ((TextView) view).getText().toString().equals(text)) return view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) { View found = find(group.getChildAt(i), text); if (found != null) return found; }
        }
        return null;
    }
    private static void waitFor(java.util.function.BooleanSupplier condition) throws Exception {
        for (int i = 0; i < 100 && !condition.getAsBoolean(); i++) { Thread.sleep(10); shadowOf(Looper.getMainLooper()).idle(); }
        assertTrue(condition.getAsBoolean());
    }
    @Test public void rendersOpensCopiesAndConfirmsDeletion() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        Fake backend = new Fake(activity);
        DesktopFilePane pane = new DesktopFilePane(activity, backend, null);
        activity.setContentView(pane);
        waitFor(() -> find(pane, "  file.txt") != null);
        assertNotNull(find(pane, "2.0 KB"));
        View folder = (View) find(pane, "▸ folder").getParent();
        folder.performClick(); folder.performClick();
        waitFor(() -> backend.scripts.contains(FileCommands.list("/home/folder")));
        waitFor(() -> find(pane, "  file.txt") != null);
        View file = (View) find(pane, "  file.txt").getParent();
        file.performClick(); pane.copySelection(false);
        assertEquals(java.util.Collections.singletonList("/home/file.txt"), FileClipboard.get().paths);
        pane.deleteSelection();
        assertFalse(backend.scripts.contains(FileCommands.delete(pane.selectedPaths())));
        View delete = find(pane, activity.getString(com.termux.R.string.files_delete));
        assertNotNull(delete); delete.performClick();
        waitFor(() -> backend.scripts.contains(FileCommands.delete(java.util.Collections.singletonList("/home/file.txt"))));
    }
}
