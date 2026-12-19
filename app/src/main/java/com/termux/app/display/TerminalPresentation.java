package com.termux.app.display;

import android.app.Presentation;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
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
    private final boolean mDesktopMode;
    private DesktopHost mDesktopHost;
    private DesktopFileHost mFileHost;
    private DesktopShellView mShell;
    private FrameLayout mRoot;
    private TerminalView mTerminalView;
    private PointerOverlay mPointerOverlay;
    private boolean mTouchpadEnabled;
    private boolean mMousePointerActive;

    public TerminalPresentation(Context outerContext, Display display, TerminalSession session,
                                Typeface typeface, int textSize, Runnable onGridSizeChanged) {
        this(outerContext, display, session, typeface, textSize, onGridSizeChanged, false, null, null);
    }

    public TerminalPresentation(Context outerContext, Display display, TerminalSession session,
                                Typeface typeface, int textSize, Runnable onGridSizeChanged, boolean desktopMode, DesktopHost host, DesktopFileHost fileHost) {
        super(outerContext, display);
        mDesktopMode = desktopMode;
        mDesktopHost = host;
        mFileHost = fileHost;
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
        mRoot = root;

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

        if (mDesktopMode) {
            mShell = new DesktopShellView(getContext(), mTerminalView, mDesktopHost, mFileHost);
            root.addView(mShell, new FrameLayout.LayoutParams(-1, -1));
        } else {
            root.addView(mTerminalView, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        }
        mPointerOverlay = new PointerOverlay(getContext(), mDesktopMode);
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
        updatePointerShape();
        if (selecting) extendPointerSelection();
    }

    void clickPointer() {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return;
        if (mDesktopMode) {
            if (mShell.hasMenu()) { mShell.clickAt(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY()); return; }
            float[] point = terminalPoint();
            if (point != null) mShell.focusAt(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
            if (point != null) mTerminalView.clickAtPointer(point[0], point[1]);
            else mShell.clickAt(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
        } else mTerminalView.clickAtPointer(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    boolean rightClickPointer() {
        if (mDesktopMode) {
            float[] point = terminalPoint();
            if (point != null) mShell.focusAt(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
            if (point != null) return mMousePointerActive && mTerminalView.rightClickAtPointer(point[0], point[1]);
            return mShell.rightClickAt(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
        }
        return mMousePointerActive && mTerminalView.rightClickAtPointer(
            mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    boolean positionMousePointer(float horizontalFraction, float verticalFraction) {
        if (!mPointerOverlay.moveTo(horizontalFraction, verticalFraction)) return false;
        mMousePointerActive = true;
        updatePointerShape();
        return true;
    }

    void extendPointerSelection() {
        if (mDesktopMode) {
            float[] point = terminalPoint();
            if (point != null) mTerminalView.extendPointerSelection(point[0], point[1]);
        } else mTerminalView.extendPointerSelection(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    void clearMousePointer() {
        if (!mMousePointerActive) return;
        mMousePointerActive = false;
        finishPointerSelection(false);
        mPointerOverlay.hide();
    }

    boolean startPointerSelection() {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return false;
        if (mDesktopMode) {
            float[] point = terminalPoint();
            return point != null && mTerminalView.startPointerSelection(point[0], point[1]);
        }
        return mTerminalView.startPointerSelection(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY());
    }

    void finishPointerSelection(boolean copy) {
        mTerminalView.finishPointerSelection(copy);
    }

    void scrollAtPointer(int rowsDown, long downTime) {
        if ((!mTouchpadEnabled && !mMousePointerActive) || !mPointerOverlay.showPointer()) return;
        if (mDesktopMode) {
            float[] point = terminalPoint();
            float x = mPointerOverlay.mPointer.getX(), y = mPointerOverlay.mPointer.getY();
            if (mShell.scrollMenuAt(x, y, rowsDown)) return;
            if (point != null) mTerminalView.scrollAtPointer(point[0], point[1], rowsDown, downTime);
            else mShell.scrollAt(x, y, rowsDown);
        } else mTerminalView.scrollAtPointer(mPointerOverlay.mPointer.getX(), mPointerOverlay.mPointer.getY(),
            rowsDown, downTime);
    }

    private float[] terminalPoint() {
        if (mTerminalView.getParent() == null || !mTerminalView.isShown()) return null;
        int[] root = new int[2], terminal = new int[2];
        mRoot.getLocationInWindow(root);
        mTerminalView.getLocationInWindow(terminal);
        float x = mPointerOverlay.mPointer.getX() + root[0] - terminal[0];
        float y = mPointerOverlay.mPointer.getY() + root[1] - terminal[1];
        return x >= 0 && y >= 0 && x < mTerminalView.getWidth() && y < mTerminalView.getHeight() ? new float[]{x, y} : null;
    }

    private void updatePointerShape() {
        if (mDesktopMode) mPointerOverlay.setIbeam(terminalPoint() != null);
    }
    boolean isTerminalFocused() { return mShell == null || mShell.isTerminalFocused(); }
    boolean onDesktopKey(int code, boolean ctrl, boolean alt, boolean shift) {
        return mShell != null && mShell.onDesktopKey(code, ctrl, alt, shift);
    }

    void focusTerminal() { if (mShell != null) mShell.focusTerminal(); }

    public void refreshDesktop() { if (mShell != null) mShell.refresh(); }

    @Override
    protected void onStop() {
        clearMousePointer();
        setTouchpadEnabled(false);
        if (mShell != null) mShell.release();
        mDesktopHost = null;
        mFileHost = null;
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
        private final boolean mDesktop;
        private boolean mIbeam;

        PointerOverlay(Context context, boolean desktop) {
            super(context);
            mDesktop = desktop;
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

        void setIbeam(boolean ibeam) { mIbeam = ibeam; invalidate(); }

        @Override
        protected void onDraw(Canvas canvas) {
            if (!mPointer.isVisible(SystemClock.uptimeMillis())) return;
            float x = mPointer.getX();
            float y = mPointer.getY();
            if (mDesktop) {
                Path path = new Path();
                if (mIbeam) {
                    path.moveTo(x - 4 * mDensity, y - 8 * mDensity);
                    path.lineTo(x + 4 * mDensity, y - 8 * mDensity);
                    path.moveTo(x, y - 8 * mDensity); path.lineTo(x, y + 8 * mDensity);
                    path.moveTo(x - 4 * mDensity, y + 8 * mDensity); path.lineTo(x + 4 * mDensity, y + 8 * mDensity);
                    mPaint.setStyle(Paint.Style.STROKE);
                } else {
                    path.moveTo(x, y); path.lineTo(x, y + 17 * mDensity);
                    path.lineTo(x + 4 * mDensity, y + 13 * mDensity);
                    path.lineTo(x + 7 * mDensity, y + 19 * mDensity);
                    path.lineTo(x + 10 * mDensity, y + 17 * mDensity);
                    path.lineTo(x + 7 * mDensity, y + 11 * mDensity);
                    path.lineTo(x + 13 * mDensity, y + 11 * mDensity); path.close();
                    mPaint.setStyle(Paint.Style.FILL_AND_STROKE);
                }
                mPaint.setColor(Color.BLACK); mPaint.setStrokeWidth(3 * mDensity); canvas.drawPath(path, mPaint);
                mPaint.setColor(Color.WHITE); mPaint.setStrokeWidth(mIbeam ? mDensity : 0); canvas.drawPath(path, mPaint);
                mPaint.setStyle(Paint.Style.FILL); return;
            }
            mPaint.setColor(Color.BLACK);
            canvas.drawCircle(x, y, 8 * mDensity, mPaint);
            mPaint.setColor(Color.WHITE);
            canvas.drawCircle(x, y, 6 * mDensity, mPaint);
        }
    }
}
