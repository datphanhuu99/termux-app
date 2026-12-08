package com.termux.app.display;

import android.os.Handler;
import android.os.Looper;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;

/** Routes finger gestures on the phone to the presented terminal. */
final class TouchpadGesture implements View.OnTouchListener {
    private static final float SCROLL_DP_PER_ROW = 16f;

    private enum State { IDLE, PENDING, MOVING, SELECTING, SCROLLING, BLOCKED }

    private final ExternalDisplayController mController;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mLongPress = this::startSelection;
    private State mState = State.IDLE;
    private float mLastX;
    private float mLastY;
    private long mLastEventTime;
    private float mScrollRemainder;
    private float mDensity;
    private int mTouchSlop;

    TouchpadGesture(ExternalDisplayController controller) {
        mController = controller;
    }

    @Override
    public boolean onTouch(View view, MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancel();
            mState = State.IDLE;
            if (!mController.isTouchpadEnabled() || event.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) return false;
            mDensity = view.getResources().getDisplayMetrics().density;
            mTouchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
            mLastX = event.getX();
            mLastY = event.getY();
            mLastEventTime = event.getEventTime();
            mState = State.PENDING;
            mHandler.postAtTime(mLongPress, event.getDownTime() + ViewConfiguration.getLongPressTimeout());
            view.getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (mState == State.IDLE) return false;

        switch (action) {
            case MotionEvent.ACTION_POINTER_DOWN:
                boolean canScroll = mState != State.BLOCKED && event.getPointerCount() == 2
                    && event.getToolType(event.getActionIndex()) == MotionEvent.TOOL_TYPE_FINGER;
                cancel();
                if (canScroll) {
                    mState = State.SCROLLING;
                    mLastY = (event.getY(0) + event.getY(1)) / 2;
                    mScrollRemainder = 0;
                }
                break;
            case MotionEvent.ACTION_MOVE:
                if (mState == State.SCROLLING) {
                    scroll(event);
                } else if (mState != State.BLOCKED) {
                    for (int i = 0; i < event.getHistorySize(); i++) {
                        move(event.getHistoricalX(i), event.getHistoricalY(i), event.getHistoricalEventTime(i));
                    }
                    move(event.getX(), event.getY(), event.getEventTime());
                }
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // Consume the remaining finger until lift so it cannot move or click the pointer.
                if (mState == State.SCROLLING) scroll(event);
                cancel();
                break;
            case MotionEvent.ACTION_UP:
                if (mState != State.BLOCKED) {
                    move(event.getX(), event.getY(), event.getEventTime());
                    if (mState == State.PENDING
                        && event.getEventTime() - event.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                        mController.clickTouchpadPointer();
                    } else if (mState == State.SELECTING) {
                        mController.finishTouchpadSelection(true);
                        mState = State.BLOCKED;
                    }
                }
                cancel();
                mState = State.IDLE;
                break;
            case MotionEvent.ACTION_CANCEL:
                cancel();
                mState = State.IDLE;
                break;
        }
        return true;
    }

    void cancel() {
        mHandler.removeCallbacks(mLongPress);
        if (mState == State.SELECTING) mController.finishTouchpadSelection(false);
        if (mState != State.IDLE) mState = State.BLOCKED;
    }

    private void startSelection() {
        if (mState == State.PENDING) {
            if (mController.startTouchpadSelection()) mState = State.SELECTING;
            else {
                mState = State.BLOCKED;
                mController.openTouchpadContextMenu();
            }
        }
    }

    private void move(float x, float y, long eventTime) {
        float dx = x - mLastX;
        float dy = y - mLastY;
        if (mState == State.PENDING) {
            if (Math.hypot(dx, dy) <= mTouchSlop) return;
            mHandler.removeCallbacks(mLongPress);
            mState = State.MOVING;
        }
        mController.moveTouchpadPointer(dx / mDensity, dy / mDensity, eventTime - mLastEventTime,
            mState == State.SELECTING);
        mLastX = x;
        mLastY = y;
        mLastEventTime = eventTime;
    }

    private void scroll(MotionEvent event) {
        float y = (event.getY(0) + event.getY(1)) / 2;
        mScrollRemainder += (mLastY - y) / mDensity;
        mLastY = y;
        int rowsDown = (int) (mScrollRemainder / SCROLL_DP_PER_ROW);
        if (rowsDown == 0) return;
        mScrollRemainder -= rowsDown * SCROLL_DP_PER_ROW;
        mController.scrollAtTouchpadPointer(rowsDown, event.getDownTime());
    }
}
