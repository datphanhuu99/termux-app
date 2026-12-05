package com.termux.app.display;

import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Maps mouse events from the phone terminal surface to the cast terminal. */
final class CastMouseInput {
    private static final int WHEEL_ROWS_PER_TICK = 3;

    private final int[] mOrigin = new int[2];
    private Integer mDeviceId;
    private boolean mTouchDown;
    private int mButtons;
    private float mDownX;
    private float mDownY;
    private boolean mDragged;
    private float mWheelRemainder;

    boolean dispatch(MotionEvent event, View surface, TerminalPresentation presentation,
                     TouchpadGesture touchpad) {
        int action = event.getActionMasked();
        boolean sameDevice = mDeviceId != null && mDeviceId == event.getDeviceId();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_HOVER_EXIT) {
            if (!sameDevice) return false;
            if (action == MotionEvent.ACTION_CANCEL || !mTouchDown) cancel(presentation);
            return true;
        }
        if (mTouchDown && !sameDevice) return false;

        switch (action) {
            case MotionEvent.ACTION_DOWN:
                if (mTouchDown) cancel(presentation);
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_BUTTON_PRESS:
            case MotionEvent.ACTION_BUTTON_RELEASE:
                // The final button release may arrive before ACTION_UP. Keep routing
                // the stream until touch-up and leave presses on phone controls alone.
                if (!mTouchDown) return false;
                break;
            case MotionEvent.ACTION_HOVER_ENTER:
            case MotionEvent.ACTION_HOVER_MOVE:
            case MotionEvent.ACTION_SCROLL:
                if (!mTouchDown && event.getButtonState() != 0) return false;
                break;
            default:
                return false;
        }

        int width = surface.getWidth();
        int height = surface.getHeight();
        if (width <= 0 || height <= 0) {
            boolean wasRouting = mTouchDown;
            if (sameDevice) cancel(presentation);
            return wasRouting;
        }
        surface.getLocationInWindow(mOrigin);
        float x = event.getX() - mOrigin[0];
        float y = event.getY() - mOrigin[1];
        boolean inside = x >= 0 && x < width && y >= 0 && y < height;
        if (!inside && !mTouchDown) {
            if (sameDevice) cancel(presentation);
            return false;
        }

        if (!sameDevice) cancel(presentation);
        touchpad.cancel();
        mDeviceId = event.getDeviceId();
        if (action == MotionEvent.ACTION_DOWN) mTouchDown = true;
        if (action == MotionEvent.ACTION_UP) mTouchDown = false;
        float horizontal = fraction(x, width);
        float vertical = fraction(y, height);
        int buttons = action == MotionEvent.ACTION_UP ? 0 : event.getButtonState();
        boolean wasPrimaryPressed = primaryPressed(mButtons);
        boolean isPrimaryPressed = primaryPressed(buttons);
        if (wasPrimaryPressed && !mDragged
            && Math.hypot(x - mDownX, y - mDownY) > ViewConfiguration.get(surface.getContext()).getScaledTouchSlop()) {
            mDragged = true;
            presentation.positionMousePointer(fraction(mDownX, width), fraction(mDownY, height));
            presentation.startPointerSelection();
        }

        if (!presentation.positionMousePointer(horizontal, vertical)) {
            cancel(presentation);
            return true;
        }
        if (!wasPrimaryPressed && isPrimaryPressed) {
            mDownX = x;
            mDownY = y;
            mDragged = false;
        } else if (wasPrimaryPressed) {
            if (mDragged) presentation.extendPointerSelection();
            if (!isPrimaryPressed) {
                boolean released = action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_BUTTON_RELEASE;
                if (mDragged) presentation.finishPointerSelection(released);
                else if (released) presentation.clickPointer();
                mDragged = false;
            }
        }

        boolean rightPressed = (buttons & ~mButtons & MotionEvent.BUTTON_SECONDARY) != 0;
        mButtons = buttons;
        if (rightPressed && !presentation.rightClickPointer()) surface.showContextMenu();
        if (action == MotionEvent.ACTION_SCROLL) {
            mWheelRemainder -= event.getAxisValue(MotionEvent.AXIS_VSCROLL) * WHEEL_ROWS_PER_TICK;
            int rowsDown = (int) mWheelRemainder;
            mWheelRemainder -= rowsDown;
            if (rowsDown != 0) presentation.scrollAtPointer(rowsDown, event.getEventTime());
        }
        return true;
    }

    void onDeviceRemoved(int deviceId, TerminalPresentation presentation) {
        if (mDeviceId != null && mDeviceId == deviceId) cancel(presentation);
    }

    void cancel(TerminalPresentation presentation) {
        mDeviceId = null;
        mTouchDown = false;
        mButtons = 0;
        mDragged = false;
        mWheelRemainder = 0;
        if (presentation != null) presentation.clearMousePointer();
    }

    private static boolean primaryPressed(int buttons) {
        return (buttons & MotionEvent.BUTTON_PRIMARY) != 0;
    }

    private static float fraction(float coordinate, int size) {
        return coordinate / Math.max(1, size - 1);
    }
}
