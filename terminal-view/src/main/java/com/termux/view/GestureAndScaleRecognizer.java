package com.termux.view;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.view.GestureDetector;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewConfiguration;

/** A combination of {@link GestureDetector} and {@link ScaleGestureDetector}. */
final class GestureAndScaleRecognizer {

    public interface Listener {
        boolean onSingleTapUp(MotionEvent e);

        boolean canSelectWithTap(MotionEvent e);

        void onMultiTap(MotionEvent e, boolean wholeLine);

        boolean onScroll(MotionEvent e2, float dx, float dy);

        boolean onFling(MotionEvent e, float velocityX, float velocityY);

        boolean onScale(float focusX, float focusY, float scale);

        boolean onDown(float x, float y);

        boolean onUp(MotionEvent e);

        void onLongPress(MotionEvent e);

        void onLongPressUp();
    }

    private final GestureDetector mGestureDetector;
    private final ScaleGestureDetector mScaleDetector;
    final Listener mListener;
    private boolean isAfterLongPress;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int touchSlop;
    private final int doubleTapSlop;
    private final Runnable confirmDoubleTap = this::confirmDoubleTap;
    private MotionEvent pendingDoubleTap;
    private float secondTapX, secondTapY;
    private boolean secondTapValid;
    private boolean consumedThirdTap;
    private boolean multiplePointers;

    public GestureAndScaleRecognizer(Context context, Listener listener) {
        mListener = listener;
        ViewConfiguration configuration = ViewConfiguration.get(context);
        touchSlop = configuration.getScaledTouchSlop();
        doubleTapSlop = configuration.getScaledDoubleTapSlop();

        mGestureDetector = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override
            public boolean onScroll(MotionEvent e1, MotionEvent e2, float dx, float dy) {
                clearPendingTap();
                return mListener.onScroll(e2, dx, dy);
            }

            @Override
            public boolean onFling(MotionEvent e1, MotionEvent e2, float velocityX, float velocityY) {
                return mListener.onFling(e2, velocityX, velocityY);
            }

            @Override
            public boolean onSingleTapUp(MotionEvent e) {
                if (pendingDoubleTap != null && !multiplePointers && isSelectionTap(e)
                    && e.getEventTime() - pendingDoubleTap.getEventTime() <= ViewConfiguration.getDoubleTapTimeout()
                    && isNear(e, pendingDoubleTap.getX(), pendingDoubleTap.getY(), doubleTapSlop)) {
                    clearPendingTap();
                    consumedThirdTap = true;
                    mListener.onMultiTap(e, true);
                    return true;
                }
                return false;
            }

            @Override
            public boolean onDown(MotionEvent e) {
                return mListener.onDown(e.getX(), e.getY());
            }

            @Override
            public void onLongPress(MotionEvent e) {
                clearPendingTap();
                mListener.onLongPress(e);
                isAfterLongPress = true;
            }
        }, null, true /* ignoreMultitouch */);

        mGestureDetector.setOnDoubleTapListener(new GestureDetector.OnDoubleTapListener() {
            @Override
            public boolean onSingleTapConfirmed(MotionEvent e) {
                return mListener.onSingleTapUp(e);
            }

            @Override
            public boolean onDoubleTap(MotionEvent e) {
                return false;
            }

            @Override
            public boolean onDoubleTapEvent(MotionEvent e) {
                switch (e.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        secondTapValid = isSelectionTap(e);
                        secondTapX = e.getX();
                        secondTapY = e.getY();
                        break;
                    case MotionEvent.ACTION_MOVE:
                        secondTapValid &= isNear(e, secondTapX, secondTapY, touchSlop);
                        break;
                    case MotionEvent.ACTION_UP:
                        if (secondTapValid && !multiplePointers && isSelectionTap(e)
                            && isNear(e, secondTapX, secondTapY, touchSlop)
                            && e.getEventTime() - e.getDownTime() < ViewConfiguration.getLongPressTimeout()) {
                            clearPendingTap();
                            pendingDoubleTap = MotionEvent.obtain(e);
                            handler.postAtTime(confirmDoubleTap, e.getEventTime() + ViewConfiguration.getDoubleTapTimeout());
                        }
                        secondTapValid = false;
                        break;
                    case MotionEvent.ACTION_CANCEL:
                        secondTapValid = false;
                        break;
                }
                return true;
            }
        });

        mScaleDetector = new ScaleGestureDetector(context, new ScaleGestureDetector.SimpleOnScaleGestureListener() {
            @Override
            public boolean onScaleBegin(ScaleGestureDetector detector) {
                return true;
            }

            @Override
            public boolean onScale(ScaleGestureDetector detector) {
                return mListener.onScale(detector.getFocusX(), detector.getFocusY(), detector.getScaleFactor());
            }
        });
        mScaleDetector.setQuickScaleEnabled(false);
    }

    public void onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) multiplePointers = false;
        if (action == MotionEvent.ACTION_POINTER_DOWN) {
            multiplePointers = true;
            clearPendingTap();
        }
        if (action == MotionEvent.ACTION_CANCEL) clearPendingTap();

        mGestureDetector.onTouchEvent(event);
        if (consumedThirdTap) {
            // Cancel the detector's pending single-tap confirmation for this third tap.
            MotionEvent cancel = MotionEvent.obtain(event);
            cancel.setAction(MotionEvent.ACTION_CANCEL);
            mGestureDetector.onTouchEvent(cancel);
            cancel.recycle();
            consumedThirdTap = false;
        }
        mScaleDetector.onTouchEvent(event);
        switch (event.getAction()) {
            case MotionEvent.ACTION_DOWN:
                isAfterLongPress = false;
                break;
            case MotionEvent.ACTION_UP:
                if (!isAfterLongPress) {
                    // This behaviour is desired when in e.g. vim with mouse events, where we do not
                    // want to move the cursor when lifting finger after a long press.
                    mListener.onUp(event);
                } else {
                    mListener.onLongPressUp();
                }
                break;
        }
    }

    private boolean isSelectionTap(MotionEvent event) {
        return event.isFromSource(InputDevice.SOURCE_TOUCHSCREEN) && mListener.canSelectWithTap(event);
    }

    private static boolean isNear(MotionEvent event, float x, float y, int slop) {
        float dx = event.getX() - x;
        float dy = event.getY() - y;
        return dx * dx + dy * dy <= slop * (float) slop;
    }

    private void confirmDoubleTap() {
        MotionEvent event = pendingDoubleTap;
        pendingDoubleTap = null;
        if (event == null) return;
        if (isSelectionTap(event)) mListener.onMultiTap(event, false);
        event.recycle();
    }

    void clearPendingTap() {
        handler.removeCallbacks(confirmDoubleTap);
        if (pendingDoubleTap != null) {
            pendingDoubleTap.recycle();
            pendingDoubleTap = null;
        }
    }

    public boolean isInProgress() {
        return mScaleDetector.isInProgress();
    }

}
