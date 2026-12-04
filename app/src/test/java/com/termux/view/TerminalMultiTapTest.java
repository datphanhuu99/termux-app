package com.termux.view;

import android.os.Looper;
import android.os.SystemClock;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ViewConfiguration;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class TerminalMultiTapTest {
    private final List<String> actions = new ArrayList<>();
    private boolean selectionEnabled = true;
    private final GestureAndScaleRecognizer recognizer = new GestureAndScaleRecognizer(
        RuntimeEnvironment.getApplication(), new GestureAndScaleRecognizer.Listener() {
            @Override public boolean onSingleTapUp(MotionEvent e) { return actions.add("single"); }
            @Override public boolean canSelectWithTap(MotionEvent e) { return selectionEnabled; }
            @Override public void onMultiTap(MotionEvent e, boolean wholeLine) {
                actions.add(wholeLine ? "line" : "word");
            }
            @Override public boolean onScroll(MotionEvent e, float dx, float dy) { return false; }
            @Override public boolean onFling(MotionEvent e, float vx, float vy) { return false; }
            @Override public boolean onScale(float x, float y, float scale) { return false; }
            @Override public boolean onDown(float x, float y) { return false; }
            @Override public boolean onUp(MotionEvent e) { return false; }
            @Override public void onLongPress(MotionEvent e) {}
            @Override public void onLongPressUp() {}
        });

    @Test
    public void aDoubleTapSelectsOnlyTheWord() {
        tap();
        tap();
        finishGestures();
        assertEquals(Arrays.asList("word"), actions);
    }

    @Test
    public void aTripleTapSelectsOnlyTheLine() {
        tap();
        tap();
        tap();
        finishGestures();
        assertEquals(Arrays.asList("line"), actions);
    }

    @Test
    public void aSingleTapKeepsItsExistingAction() {
        tap();
        finishGestures();
        assertEquals(Arrays.asList("single"), actions);
    }

    @Test
    public void mouseReportingCanDisableTapSelection() {
        selectionEnabled = false;
        tap();
        tap();
        finishGestures();
        assertEquals(0, actions.size());
    }

    private void tap() {
        long down = SystemClock.uptimeMillis();
        send(down, MotionEvent.ACTION_DOWN);
        shadowOf(Looper.getMainLooper()).idleFor(20, TimeUnit.MILLISECONDS);
        send(down, MotionEvent.ACTION_UP);
        shadowOf(Looper.getMainLooper()).idleFor(60, TimeUnit.MILLISECONDS);
    }

    private void send(long down, int action) {
        MotionEvent event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 30f, 50f, 0);
        event.setSource(InputDevice.SOURCE_TOUCHSCREEN);
        recognizer.onTouchEvent(event);
        event.recycle();
    }

    private void finishGestures() {
        shadowOf(Looper.getMainLooper()).idleFor(ViewConfiguration.getDoubleTapTimeout() + 1L, TimeUnit.MILLISECONDS);
    }
}
