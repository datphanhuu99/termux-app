package com.termux.app.files;

import android.app.AlertDialog;
import android.app.Application;
import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

/** TMX-90: dialog buttons were inflated as MaterialButton with surface-coloured text (invisible). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class DialogThemeTest {
    public static class Host extends AppCompatActivity {
        @Override protected void onCreate(Bundle b) { setTheme(R.style.Theme_TermuxApp_ExtraKeys); super.onCreate(b); }
    }

    @Test
    public void dialogButtonsUseAccentText() {
        try (ActivityController<Host> c = Robolectric.buildActivity(Host.class).setup()) {
            AlertDialog d = new AlertDialog.Builder(c.get(), R.style.TermuxTerminalLinkDialog).setTitle("t")
                .setPositiveButton("OK", null).setNegativeButton("No", null).show();
            int accent = ContextCompat.getColor(c.get(), R.color.terminal_ui_accent);
            assertEquals(accent, d.getButton(AlertDialog.BUTTON_POSITIVE).getCurrentTextColor());
            assertEquals(accent, d.getButton(AlertDialog.BUTTON_NEGATIVE).getCurrentTextColor());
        }
    }
}
