package com.termux.app.files;

import static org.junit.Assert.*;

import android.app.Application;
import android.app.Dialog;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageButton;

import androidx.appcompat.app.AppCompatActivity;

import com.termux.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** TMX-108: the clipboard sheet lists items, drops one at a time, and clears all. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class ClipboardSheetTest {
    public static class Host extends AppCompatActivity {
        @Override protected void onCreate(Bundle b) { setTheme(R.style.Theme_TermuxApp_ExtraKeys); super.onCreate(b); }
    }

    @After public void tearDown() { FileClipboard.clear(); }

    private static void collect(View v, String description, List<View> out) {
        if (v instanceof ImageButton && description.contentEquals(String.valueOf(v.getContentDescription()))) out.add(v);
        if (v instanceof ViewGroup) for (int i = 0; i < ((ViewGroup) v).getChildCount(); i++) collect(((ViewGroup) v).getChildAt(i), description, out);
    }

    private List<View> buttons(Dialog d, String description) {
        List<View> out = new ArrayList<>();
        collect(d.getWindow().getDecorView(), description, out);
        return out;
    }

    @Test public void removeButtonDropsOneItemAndLastOneClearsClipboard() {
        Host activity = Robolectric.buildActivity(Host.class).setup().get();
        FileClipboard.set(new FileClipboard.Clip(new FileBackend(activity), Arrays.asList("/d/a", "/d/b"), false));
        int[] changes = {0};
        new ClipboardSheet(activity, () -> changes[0]++).show();
        Dialog d = ShadowDialog.getLatestDialog();
        String remove = activity.getString(R.string.files_clip_remove);
        assertEquals(2, buttons(d, remove).size());
        buttons(d, remove).get(0).performClick();
        assertEquals(Arrays.asList("/d/b"), FileClipboard.get().paths);
        assertEquals(1, buttons(d, remove).size());
        buttons(d, remove).get(0).performClick();
        assertNull(FileClipboard.get());
        assertTrue(changes[0] >= 2);
        assertFalse(d.isShowing());
    }
}
