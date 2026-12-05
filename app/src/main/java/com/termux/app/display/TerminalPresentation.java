package com.termux.app.display;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.Display;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;

import com.termux.terminal.TerminalSession;
import com.termux.view.TerminalView;

/** Full-display terminal presentation. This view owns the terminal grid size. */
public final class TerminalPresentation extends Presentation {

    private final TerminalSession mInitialSession;
    private final Typeface mInitialTypeface;
    private final int mInitialTextSize;
    private final Runnable mOnGridSizeChanged;
    private TerminalView mTerminalView;
    private PointerOverlay mPointerOverlay;
    private boolean mTouchpadEnabled;
    private boolean mMousePointerActive;

    public TerminalPresentation(Context outerContext, Display display, TerminalSession session,
                                Typeface typeface, int textSize, Runnable onGridSizeChanged) {
        super(outerContext, display);
        mInitialSession = session;
        mInitialTypeface = typeface;
        mInitialTextSize = textSize;
        mOnGridSizeChanged = onGridSizeChanged;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE |
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);

        FrameLayout root = new FrameLayout(getContext());
        root.setBackgroundColor(Color.BLACK);

        mTerminalView = new TerminalView(getContext(), null);
        mTerminalView.setTerminalViewClient(new PresentationTerminalViewClient());
        mTerminalView.setFocusable(false);
        mTerminalView.setFocusableInTouchMode(false);
        mTerminalView.setTextSize(mInitialTextSize);
        mTerminalView.setTypeface(mInitialTypeface);
        mTerminalView.setSizeOwner(true);
        if (mInitialSession != null) mTerminalView.attachSession(mInitialSession);
        mTerminalView.addOnLayoutChangeListener((v, left, top, right, bottom,
                                                  oldLeft, oldTop, oldRight, oldBottom) -> {
            if ((right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) &&
                mOnGridSizeChanged != null) {
                mTerminalView.post(mOnGridSizeChanged);
            }
        });

        root.addView(mTerminalView, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        mPointerOverlay = new PointerOverlay(getContext());
        root.addView(mPointerOverlay, new FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        setContentView(root);
    }

    boolean isTouchpadEnabled() {
        return mTouchpadEnabled;
    }

    void setTouchpadEnabled(boolean enabled) {
        mTouchpadEnabled = enabled;
        if (!enabled && !mMousePointerActive) {
            finishPointerSelection(false);
            mPointerOverlay.hide();
        }
    }

    void movePointer(float dx, float dy, long elapsedMs, boolean selecting) {
        if (!mTouchpadEnabled) return;
        mPointerOverlay.move(dx, dy, elapsedMs);
        if (selecting) extendPointerSelection();
    }

    void clickPointer() {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return;
        mTerminalView.clickAtPointer(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    boolean rightClickPointer() {
        return mMousePointerActive && mTerminalView.rightClickAtPointer(
            mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    boolean positionMousePointer(float horizontalFraction, float verticalFraction) {
        if (!mPointerOverlay.moveTo(horizontalFraction, verticalFraction)) return false;
        mMousePointerActive = true;
        return true;
    }

    void extendPointerSelection() {
        mTerminalView.extendPointerSelection(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    void clearMousePointer() {
        if (!mMousePointerActive) return;
        mMousePointerActive = false;
        finishPointerSelection(false);
        mPointerOverlay.hide();
    }

    boolean startPointerSelection() {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return false;
        return mTerminalView.startPointerSelection(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    void finishPointerSelection(boolean copy) {
        mTerminalView.finishPointerSelection(copy);
    }

    void scrollAtPointer(int rowsDown, long downTime) {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return;
        mTerminalView.scrollAtPointer(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY(),
            rowsDown, downTime);
    }

    @Override
    protected void onStop() {
        clearMousePointer();
        setTouchpadEnabled(false);
        super.onStop();
    }

    public void attachSession(TerminalSession session) {
        if (mTerminalView != null) mTerminalView.attachSession(session);
    }

    public void onScreenUpdated() {
        if (mTerminalView != null) {
            mTerminalView.onScreenUpdated((mTouchpadEnabled || mMousePointerActive) && mTerminalView.getTopRow() < 0
                && mTerminalView.mEmulator != null && !mTerminalView.mEmulator.isMouseTrackingActive());
        }
    }

    public void setTextSize(int textSize) {
        if (mTerminalView != null) {
            mTerminalView.setTextSize(textSize);
            notifyGridSizeChanged();
        }
    }

    public void setTypeface(Typeface typeface) {
        if (mTerminalView != null) {
            mTerminalView.setTypeface(typeface);
            notifyGridSizeChanged();
        }
    }

    public void invalidateTerminalView() {
        if (mTerminalView != null) mTerminalView.invalidate();
    }

    private void notifyGridSizeChanged() {
        if (mOnGridSizeChanged != null) mOnGridSizeChanged.run();
    }

    private static final class PointerOverlay extends View {
        private final TouchpadPointer mPointer = new TouchpadPointer();
        private final Paint mPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Runnable mHide = this::hide;
        private final float mDensity;

        PointerOverlay(Context context) {
            super(context);
            mDensity = getResources().getDisplayMetrics().density;
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            super.onSizeChanged(width, height, oldWidth, oldHeight);
            mPointer.setBounds(width, height, mDensity);
        }

        void move(float dx, float dy, long elapsedMs) {
            if (mPointer.move(dx, dy, elapsedMs, SystemClock.uptimeMillis())) scheduleHide();
        }

        boolean moveTo(float horizontalFraction, float verticalFraction) {
            if (!mPointer.moveTo(horizontalFraction, verticalFraction, SystemClock.uptimeMillis())) return false;
            scheduleHide();
            return true;
        }

        boolean showPointer() {
            if (!mPointer.show(SystemClock.uptimeMillis())) return false;
            scheduleHide();
            return true;
        }

        private void scheduleHide() {
            removeCallbacks(mHide);
            postDelayed(mHide, TouchpadPointer.IDLE_TIMEOUT_MS);
            invalidate();
        }

        void hide() {
            removeCallbacks(mHide);
            mPointer.hide();
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!mPointer.isVisible(SystemClock.uptimeMillis())) return;
            float x = mPointer.getX();
            float y = mPointer.getY();
            mPaint.setColor(Color.BLACK);
            canvas.drawCircle(x, y, 8 * mDensity, mPaint);
            mPaint.setColor(Color.WHITE);
            canvas.drawCircle(x, y, 6 * mDensity, mPaint);
        }
    }
}
