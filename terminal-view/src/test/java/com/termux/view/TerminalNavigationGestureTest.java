package com.termux.view;

import android.view.KeyEvent;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class TerminalNavigationGestureTest {
    private final TerminalNavigationGesture gesture = new TerminalNavigationGesture();

    @Test
    public void arrowFollowsDominantAxis() {
        assertArrow(-40, 15, KeyEvent.KEYCODE_DPAD_LEFT);
        assertArrow(40, 15, KeyEvent.KEYCODE_DPAD_RIGHT);
        assertArrow(15, -40, KeyEvent.KEYCODE_DPAD_UP);
        assertArrow(15, 40, KeyEvent.KEYCODE_DPAD_DOWN);
    }

    @Test
    public void shortSwipeDoesNotSendKey() {
        gesture.begin(1, 10, 20);
        assertEquals(0, gesture.move(18, 27, 12));
        assertEquals(0, gesture.getRepeatKey());
    }

    @Test
    public void swipeLocksArrowUntilGestureEnds() {
        gesture.begin(1, 0, 0);
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, gesture.move(20, 0, 12));
        assertEquals(0, gesture.move(0, -40, 12));
        assertEquals(KeyEvent.KEYCODE_DPAD_RIGHT, gesture.getRepeatKey());
        gesture.end();
        assertEquals(0, gesture.getRepeatKey());
        assertEquals(0, gesture.move(0, -40, 12));
    }

    @Test
    public void twoFingerSwipeOnlyPagesVerticallyAndDoesNotRepeat() {
        gesture.begin(2, 50, 50);
        assertEquals(0, gesture.move(80, 55, 12));
        assertEquals(KeyEvent.KEYCODE_PAGE_UP, gesture.move(50, 25, 12));
        assertEquals(0, gesture.getRepeatKey());
        assertEquals(0, gesture.move(50, 75, 12));

        gesture.begin(2, 50, 50);
        assertEquals(KeyEvent.KEYCODE_PAGE_DOWN, gesture.move(50, 75, 12));
    }

    private void assertArrow(float dx, float dy, int keyCode) {
        gesture.begin(1, 0, 0);
        assertEquals(keyCode, gesture.move(dx, dy, 12));
    }
}
