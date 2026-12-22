package com.termux.app.terminal;

import android.view.MotionEvent;
import android.view.View;

import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Detects a swipe inward from the right edge of the terminal view, used to open the quick session sheet. */
public final class SessionEdgeSwipe {

    private static final int EDGE_WIDTH_DP = 24;
    private static final int VERTICAL_SLOP_DP = 20;
    private static final int TRIGGER_DISTANCE_DP = 52;

    private final View mTarget;
    private boolean mCandidate;
    private boolean mConsumed;
    private float mStartX;
    private float mStartY;

    public SessionEdgeSwipe(View target) {
        mTarget = target;
    }

    /**
     * @param armable checked on ACTION_DOWN only: whether a swipe may start now.
     * @param dispatchCancel forwards the synthesized ACTION_CANCEL to the normal dispatch.
     * @return true if the event belongs to the swipe and must not reach the views.
     */
    public boolean onTouchEvent(MotionEvent event, BooleanSupplier armable, Consumer<MotionEvent> dispatchCancel,
                                Runnable onSwipe) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            mConsumed = false;
            mCandidate = armable.getAsBoolean() && startsAtEdge(event);
        } else if (mConsumed) {
            return true;
        } else if (mCandidate && action == MotionEvent.ACTION_MOVE) {
            return onMove(event, dispatchCancel, onSwipe);
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL
            || action == MotionEvent.ACTION_UP) {
            mCandidate = false;
        }
        return false;
    }

    private boolean startsAtEdge(MotionEvent event) {
        int[] location = new int[2];
        mTarget.getLocationOnScreen(location);
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mTarget);
        int gestureInset = insets == null ? 0 : insets.getInsets(WindowInsetsCompat.Type.systemGestures()).right;
        float right = location[0] + mTarget.getWidth() - gestureInset;
        mStartX = event.getRawX();
        mStartY = event.getRawY();
        return mStartX <= right && mStartX >= right - dp(EDGE_WIDTH_DP)
            && mStartY >= location[1] && mStartY < location[1] + mTarget.getHeight();
    }

    private boolean onMove(MotionEvent event, Consumer<MotionEvent> dispatchCancel, Runnable onSwipe) {
        float inward = mStartX - event.getRawX();
        float vertical = Math.abs(event.getRawY() - mStartY);
        if (vertical > dp(VERTICAL_SLOP_DP) && vertical > inward) {
            mCandidate = false;
        } else if (inward >= dp(TRIGGER_DISTANCE_DP) && inward > 2 * vertical) {
            mCandidate = false;
            mConsumed = true;
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            dispatchCancel.accept(cancel);
            cancel.recycle();
            onSwipe.run();
            return true;
        }
        return false;
    }

    private float dp(int dp) {
        return dp * mTarget.getResources().getDisplayMetrics().density;
    }
}
