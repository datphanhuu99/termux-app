package com.termux.view;

import android.view.KeyEvent;

/** Tracks one swipe from its origin until a key is chosen or the touch ends. */
final class TerminalNavigationGesture {
    private int pointerCount;
    private float startX;
    private float startY;
    private int key;

    void begin(int pointerCount, float x, float y) {
        this.pointerCount = pointerCount;
        startX = x;
        startY = y;
        key = 0;
    }

    int move(float x, float y, float threshold) {
        if (pointerCount == 0 || key != 0) return 0;

        float dx = x - startX;
        float dy = y - startY;
        boolean vertical = Math.abs(dy) >= Math.abs(dx);
        if (Math.max(Math.abs(dx), Math.abs(dy)) < threshold) return 0;

        if (pointerCount == 2) {
            if (vertical) key = dy < 0 ? KeyEvent.KEYCODE_PAGE_UP : KeyEvent.KEYCODE_PAGE_DOWN;
        } else if (vertical) {
            key = dy < 0 ? KeyEvent.KEYCODE_DPAD_UP : KeyEvent.KEYCODE_DPAD_DOWN;
        } else {
            key = dx < 0 ? KeyEvent.KEYCODE_DPAD_LEFT : KeyEvent.KEYCODE_DPAD_RIGHT;
        }
        return key;
    }

    int getRepeatKey() {
        return pointerCount == 1 ? key : 0;
    }

    boolean isTap() {
        return pointerCount == 1 && key == 0;
    }

    void end() {
        pointerCount = 0;
        key = 0;
    }
}
