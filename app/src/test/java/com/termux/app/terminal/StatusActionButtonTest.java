package com.termux.app.terminal;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;

import com.termux.R;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = android.app.Application.class)
public class StatusActionButtonTest {
    private static final String ID = "status-action-test";

    @After
    public void clear() {
        TerminalStatus.clear(ID);
    }

    private Activity activity() {
        Activity activity = Robolectric.buildActivity(Activity.class).get();
        activity.setTheme(R.style.Theme_TermuxApp_Settings);
        return activity;
    }

    private TerminalStatus status() {
        return TerminalStatus.STATUSES.getValue().get(ID);
    }

    @Test
    public void progressShowsCancelIconWithLargeTouchTargetAndRunsAction() {
        Activity activity = activity();
        AtomicInteger cancelled = new AtomicInteger();
        TerminalStatus.progress(ID, R.string.terminal_status_uploading, 10, "x",
            R.string.attachment_cancel, c -> cancelled.incrementAndGet());
        View view = StatusActionButton.create(activity, status(), null);
        assertTrue(view instanceof ImageButton);
        assertEquals(activity.getString(R.string.attachment_cancel), view.getContentDescription());
        int target = activity.getResources().getDimensionPixelSize(R.dimen.terminal_ui_touch_target);
        assertTrue(view.getMinimumWidth() >= target && view.getMinimumHeight() >= target);
        view.performClick();
        assertEquals(1, cancelled.get());
    }

    @Test
    public void errorShowsRetryButtonAndAcknowledgesBeforeAction() {
        Activity activity = activity();
        AtomicInteger order = new AtomicInteger();
        AtomicInteger retried = new AtomicInteger();
        TerminalStatus.error(ID, R.string.terminal_status_upload_failed, "boom",
            R.string.attachment_retry, c -> retried.set(order.incrementAndGet()));
        View view = StatusActionButton.create(activity, status(), () -> order.incrementAndGet());
        assertTrue(view instanceof Button);
        assertEquals("Retry", ((Button) view).getText().toString());
        view.performClick();
        assertEquals(2, retried.get());
    }

    @Test
    public void statusWithoutActionHasNoButton() {
        TerminalStatus.progress(ID, R.string.terminal_status_uploading, 10, "x");
        assertNull(StatusActionButton.create(activity(), status(), null));
    }
}
