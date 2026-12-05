package com.termux.app.display;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;

import androidx.core.util.Consumer;

import com.termux.R;

/** Dims and covers the activity window without taking touch or keyboard focus. */
@SuppressWarnings("deprecation")
public final class BlankScreen {
    private static final long EXIT_HOLD_MS = 1000;
    private static final int IMMERSIVE_FLAGS = View.SYSTEM_UI_FLAG_FULLSCREEN
        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY;

    private final Window mWindow;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final int mTouchSlop;
    private FrameLayout mOverlay;
    private float mPreviousBrightness;
    private int mPreviousSystemUi;
    private Runnable mExitHold;
    private MotionEvent mHoldStart;
    private boolean mConsumeTouch;

    public BlankScreen(Window window) {
        mWindow = window;
        mTouchSlop = ViewConfiguration.get(window.getContext()).getScaledTouchSlop();
    }

    public boolean isActive() {
        return mOverlay != null;
    }

    public void enter() {
        if (isActive()) return;
        FrameLayout decor = (FrameLayout) mWindow.getDecorView();
        mPreviousSystemUi = decor.getSystemUiVisibility();
        mPreviousBrightness = mWindow.getAttributes().screenBrightness;

        mOverlay = new FrameLayout(decor.getContext());
        mOverlay.setBackgroundColor(Color.BLACK);
        mOverlay.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);

        TextView hint = new TextView(decor.getContext());
        hint.setText(R.string.msg_blank_screen_exit);
        hint.setTextColor(Color.WHITE);
        hint.setGravity(Gravity.CENTER);
        mOverlay.addView(hint, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        decor.addView(mOverlay, new FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        setBrightness(WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_OFF);
        decor.setSystemUiVisibility(mPreviousSystemUi | IMMERSIVE_FLAGS);
        hint.animate().alpha(0f).setStartDelay(2400).setDuration(400)
            .withEndAction(() -> hint.setVisibility(View.GONE)).start();
    }

    public boolean exit() {
        if (!isActive()) return false;
        cancelHold();
        FrameLayout decor = (FrameLayout) mWindow.getDecorView();
        decor.removeView(mOverlay);
        mOverlay = null;
        setBrightness(mPreviousBrightness);
        decor.setSystemUiVisibility(mPreviousSystemUi);
        return true;
    }

    private void setBrightness(float brightness) {
        WindowManager.LayoutParams attributes = mWindow.getAttributes();
        attributes.screenBrightness = brightness;
        mWindow.setAttributes(attributes);
    }

    /** Observes the gesture while letting the active terminal or touchpad handle ordinary input. */
    public boolean onTouchEvent(MotionEvent event, Consumer<MotionEvent> cancelTouch) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) mConsumeTouch = false;
        if (mConsumeTouch) {
            if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) mConsumeTouch = false;
            return true;
        }
        if (!isActive()) return false;

        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            cancelHold();
            if (event.getPointerCount() == 2 && event.getToolType(0) == MotionEvent.TOOL_TYPE_FINGER
                && event.getToolType(1) == MotionEvent.TOOL_TYPE_FINGER) {
                mHoldStart = MotionEvent.obtainNoHistory(event);
                mExitHold = () -> {
                    mHoldStart.setAction(MotionEvent.ACTION_CANCEL);
                    cancelTouch.accept(mHoldStart);
                    mConsumeTouch = true;
                    exit();
                };
                mHandler.postAtTime(mExitHold, event.getEventTime() + EXIT_HOLD_MS);
            }
        } else if (action != MotionEvent.ACTION_MOVE || movedBeyondSlop(event)) {
            cancelHold();
        }
        return false;
    }

    private boolean movedBeyondSlop(MotionEvent event) {
        if (mHoldStart == null) return false;
        for (int i = 0; i < 2; i++) {
            int index = event.findPointerIndex(mHoldStart.getPointerId(i));
            if (index < 0) return true;
            float x = mHoldStart.getX(i);
            float y = mHoldStart.getY(i);
            for (int h = 0; h < event.getHistorySize(); h++) {
                if (Math.hypot(event.getHistoricalX(index, h) - x, event.getHistoricalY(index, h) - y)
                    > mTouchSlop) return true;
            }
            if (Math.hypot(event.getX(index) - x, event.getY(index) - y) > mTouchSlop) return true;
        }
        return false;
    }

    private void cancelHold() {
        if (mHoldStart == null) return;
        mHandler.removeCallbacks(mExitHold);
        mHoldStart.recycle();
        mHoldStart = null;
        mExitHold = null;
    }
}
