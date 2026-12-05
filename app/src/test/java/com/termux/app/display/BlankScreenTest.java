package com.termux.app.display;

import android.app.Activity;
import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class BlankScreenTest {
    private final Window window = Robolectric.buildActivity(Activity.class).setup().get().getWindow();
    private final BlankScreen blankScreen = new BlankScreen(window);
    private int lastCancelledAction = -1;

    @Test
    public void restoresWindowAttributesAndRemovesOverlay() {
        FrameLayout decor = (FrameLayout) window.getDecorView();
        int childCount = decor.getChildCount();
        WindowManager.LayoutParams attributes = window.getAttributes();
        attributes.screenBrightness = 0.6f;
        window.setAttributes(attributes);
        decor.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LOW_PROFILE);

        blankScreen.enter();
        assertEquals(0f, window.getAttributes().screenBrightness, 0f);
        assertEquals(childCount + 1, decor.getChildCount());
        assertTrue((decor.getSystemUiVisibility() & View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY) != 0);

        assertTrue(blankScreen.exit());
        assertEquals(0.6f, window.getAttributes().screenBrightness, 0f);
        assertEquals(View.SYSTEM_UI_FLAG_LOW_PROFILE, decor.getSystemUiVisibility());
        assertEquals(childCount, decor.getChildCount());
        assertFalse(blankScreen.exit());
    }

    @Test
    public void onlyStationaryTwoFingerHoldExitsAndCancelsUnderlyingTouch() {
        blankScreen.enter();
        int secondFingerDown = MotionEvent.ACTION_POINTER_DOWN | (1 << MotionEvent.ACTION_POINTER_INDEX_SHIFT);

        assertFalse(touch(secondFingerDown, 2, 20));
        assertFalse(touch(MotionEvent.ACTION_MOVE, 2, 100));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1));
        assertTrue(blankScreen.isActive());
        assertEquals(-1, lastCancelledAction);

        assertFalse(touch(MotionEvent.ACTION_DOWN, 1, 20));
        assertFalse(touch(secondFingerDown, 2, 20));
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(999));
        assertTrue(blankScreen.isActive());
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1));
        assertFalse(blankScreen.isActive());
        assertEquals(MotionEvent.ACTION_CANCEL, lastCancelledAction);
        assertTrue(touch(MotionEvent.ACTION_UP, 1, 20));
        assertFalse(touch(MotionEvent.ACTION_DOWN, 1, 20));
    }

    private boolean touch(int action, int count, float firstX) {
        MotionEvent.PointerProperties[] pointers = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] positions = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            pointers[i] = new MotionEvent.PointerProperties();
            pointers[i].id = i;
            pointers[i].toolType = MotionEvent.TOOL_TYPE_FINGER;
            positions[i] = new MotionEvent.PointerCoords();
            positions[i].x = i == 0 ? firstX : 60;
            positions[i].y = 40;
        }
        long now = SystemClock.uptimeMillis();
        MotionEvent event = MotionEvent.obtain(now, now, action, count, pointers, positions,
            0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
        try {
            return blankScreen.onTouchEvent(event, cancel -> lastCancelledAction = cancel.getActionMasked());
        } finally {
            event.recycle();
        }
    }
}
