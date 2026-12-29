package com.termux.app.attachment;

import android.app.Activity;
import android.content.DialogInterface;

import androidx.appcompat.app.AlertDialog;

import com.termux.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class AttachmentBusyDialogTest {
    private AlertDialog open(AtomicInteger picked) {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.setTheme(R.style.Theme_TermuxApp_Settings);
        return AttachmentBusyDialog.show(activity, picked::incrementAndGet);
    }

    @Test
    public void confirmCancelsAndPicksAgain() {
        AtomicInteger picked = new AtomicInteger();
        AlertDialog dialog = open(picked);
        assertEquals("Cancel and choose another image?",
            dialog.getContext().getString(R.string.attachment_busy_title));
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(1, picked.get());
    }

    @Test
    public void keepUploadingDoesNothing() {
        AtomicInteger picked = new AtomicInteger();
        AlertDialog dialog = open(picked);
        dialog.getButton(DialogInterface.BUTTON_NEGATIVE).performClick();
        org.robolectric.shadows.ShadowLooper.idleMainLooper();
        assertEquals(0, picked.get());
        assertFalse(dialog.isShowing());
    }
}
