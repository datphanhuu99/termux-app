package com.termux.app.display;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.hardware.display.DisplayManager;
import android.hardware.input.InputManager;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.MotionEvent;
import android.view.KeyEvent;
import java.util.HashSet;
import java.util.Set;
import android.view.View;
import android.view.WindowManager;

import androidx.annotation.Nullable;

import com.termux.terminal.TerminalSession;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

/** Coordinates presentation displays and the terminal Presentation hosted on one of them. */
public final class ExternalDisplayController implements DisplayManager.DisplayListener,
        InputManager.InputDeviceListener {

    public interface Listener {
        void onPresentationStateChanged(boolean presenting, @Nullable String displayName);
        void onExternalDisplayAvailabilityChanged(boolean available);
        default void onPresentationStartFailed() {}
    }

    private static final int MIN_TEXT_SIZE_PX = 8;
    private static final int MAX_TEXT_SIZE_PX = 64;
    private static final int TEXT_SIZE_STEP_PX = 2;

    private final Activity mActivity;
    private final DisplayManager mDisplayManager;
    private final InputManager mInputManager;
    private final Runnable mOnGridSizeChanged;
    private final TouchpadGesture mTouchpadGesture = new TouchpadGesture(this);
    private final CastMouseInput mMouseInput = new CastMouseInput();
    private final ExternalDisplayState mState = new ExternalDisplayState(
        MIN_TEXT_SIZE_PX, MAX_TEXT_SIZE_PX, TEXT_SIZE_STEP_PX, 14);

    private DesktopHost mDesktopHost;
    private DesktopFileHost mDesktopFileHost;
    private Listener mListener;
    private TerminalPresentation mPresentation;
    private AlertDialog mDisplayPicker;
    private TerminalSession mSession;
    private Typeface mTypeface = Typeface.MONOSPACE;
    private String mPresentationDisplayName;
    private boolean mDisplayListenerRegistered;
    private boolean mDesktopMode;
    private boolean mUserTextSize;
    private final Set<Integer> mConsumedKeys = new HashSet<>();

    public ExternalDisplayController(Activity activity, Typeface typeface, Runnable onGridSizeChanged) {
        mActivity = activity;
        mDisplayManager = (DisplayManager) activity.getSystemService(Context.DISPLAY_SERVICE);
        mInputManager = (InputManager) activity.getSystemService(Context.INPUT_SERVICE);
        mOnGridSizeChanged = onGridSizeChanged;
        if (typeface != null) mTypeface = typeface;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(activity);
        mDesktopMode = prefs == null || "desktop".equals(prefs.getCastMode());
        refreshDisplays(false);
    }

    public void setListener(Listener listener) {
        mListener = listener;
        if (listener != null) {
            listener.onExternalDisplayAvailabilityChanged(mState.hasExternalDisplay());
            listener.onPresentationStateChanged(mState.isPresenting(), mPresentationDisplayName);
        }
    }

    public void setDesktopHost(DesktopHost host) { mDesktopHost = host; }

    public void setDesktopFileHost(DesktopFileHost host) { mDesktopFileHost = host; }

    public boolean isDesktopMode() {
        return mDesktopMode;
    }

    public void setDesktopMode(boolean desktop) {
        mDesktopMode = desktop;
        TermuxAppSharedPreferences prefs = TermuxAppSharedPreferences.build(mActivity);
        if (prefs != null) prefs.setCastMode(desktop ? "desktop" : "terminal");
        if (isPresenting()) {
            int id = mState.getPresentingDisplayId();
            stopPresenting();
            Display display = mDisplayManager.getDisplay(id);
            if (display != null && display.isValid()) showOnDisplay(display);
        }
    }

    public void onSessionsChanged() { if (mPresentation != null) mPresentation.refreshDesktop(); }

    public void onStart() {
        if (!mDisplayListenerRegistered) {
            mDisplayManager.registerDisplayListener(this, null);
            if (mInputManager != null) {
                mInputManager.registerInputDeviceListener(this, new Handler(Looper.getMainLooper()));
            }
            mDisplayListenerRegistered = true;
        }
        refreshDisplays(true);
    }

    public void onStop() {
        cancelMouseInput();
        mTouchpadGesture.cancel();
        if (mDisplayPicker != null) {
            mDisplayPicker.dismiss();
            mDisplayPicker = null;
        }
        if (mDisplayListenerRegistered) {
            mDisplayManager.unregisterDisplayListener(this);
            if (mInputManager != null) mInputManager.unregisterInputDeviceListener(this);
            mDisplayListenerRegistered = false;
        }
    }

    public void onDestroy() {
        onStop();
        stopPresenting();
        mListener = null;
        mSession = null;
        mDesktopHost = null;
        mDesktopFileHost = null;
    }

    public boolean hasExternalDisplay() {
        return mState.hasExternalDisplay();
    }

    public boolean isPresenting() {
        return mState.isPresenting();
    }

    public boolean isTouchpadEnabled() {
        return mPresentation != null && mPresentation.isTouchpadEnabled();
    }

    public View.OnTouchListener getTouchpadGestureListener() {
        return mTouchpadGesture;
    }

    private boolean isDesktopPresenting() {
        return mPresentation != null && mPresentation.isShowing() && isDesktopMode();
    }

    public boolean isDesktopTerminalInputBlocked() {
        return isDesktopPresenting() && !mPresentation.isTerminalFocused();
    }

    public boolean dispatchDesktopKey(KeyEvent event) {
        if (!isDesktopPresenting()) {
            mConsumedKeys.clear(); return false;
        }
        // Keys typed on the phone (soft keyboard) are meant for the phone terminal.
        if (DesktopKeys.isSoftKeyboardEvent(event.getDeviceId(), event.getFlags())) {
            onPhoneTerminalInput();
            return false;
        }
        int code = event.getKeyCode();
        if (event.getAction() == KeyEvent.ACTION_UP && mConsumedKeys.remove(code)) return true;
        if (code == KeyEvent.KEYCODE_BACK || code == KeyEvent.KEYCODE_HOME || code == KeyEvent.KEYCODE_VOLUME_UP
                || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE) return false;
        if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) mConsumedKeys.remove(code);
        boolean consumed = event.getAction() == KeyEvent.ACTION_DOWN && mPresentation.onDesktopKey(code,
            event.isCtrlPressed(), event.isAltPressed(), event.isShiftPressed());
        consumed |= isDesktopTerminalInputBlocked() || mConsumedKeys.contains(code);
        if (consumed && event.getAction() == KeyEvent.ACTION_DOWN) mConsumedKeys.add(code);
        return consumed;
    }

    /** Input typed or tapped on the phone terminal moves desktop focus back to the terminal. */
    public void onPhoneTerminalInput() {
        if (isDesktopPresenting() && !mPresentation.isTerminalFocused()) mPresentation.focusTerminal();
    }

    public boolean dispatchMouseEvent(MotionEvent event, View terminalSurface) {
        return mPresentation != null && mPresentation.isShowing()
            && mMouseInput.dispatch(event, terminalSurface, mPresentation, mTouchpadGesture);
    }

    public void cancelMouseInput() {
        mMouseInput.cancel(mPresentation);
    }

    @Override public void onInputDeviceAdded(int deviceId) {}
    @Override public void onInputDeviceChanged(int deviceId) {}

    @Override
    public void onInputDeviceRemoved(int deviceId) {
        mMouseInput.onDeviceRemoved(deviceId, mPresentation);
    }

    public void setTouchpadEnabled(boolean enabled) {
        if (!enabled) mTouchpadGesture.cancel();
        if (mPresentation != null) mPresentation.setTouchpadEnabled(enabled);
    }

    void moveTouchpadPointer(float dx, float dy, long elapsedMs, boolean selecting) {
        if (mPresentation != null) mPresentation.movePointer(dx, dy, elapsedMs, selecting);
    }

    void clickTouchpadPointer() {
        if (mPresentation != null) mPresentation.clickPointer();
    }

    void openTouchpadContextMenu() {
        if (mPresentation != null && isTouchpadEnabled()) mPresentation.rightClickPointer();
    }

    boolean startTouchpadSelection() {
        return mPresentation != null && mPresentation.startPointerSelection();
    }

    void finishTouchpadSelection(boolean copy) {
        if (mPresentation != null) mPresentation.finishPointerSelection(copy);
    }

    void scrollAtTouchpadPointer(int rowsDown, long downTime) {
        if (mPresentation != null) mPresentation.scrollAtPointer(rowsDown, downTime);
    }

    public void startPresenting() {
        if (isPresenting() || mActivity.isFinishing() || mActivity.isDestroyed()) return;
        Display[] displays = getPresentationDisplays();
        updateStateDisplays(displays);
        notifyAvailability();
        if (displays.length == 0) return;

        if (displays.length == 1) {
            showOnDisplay(findDisplay(displays, mState.chooseDefaultDisplay()));
            return;
        }

        CharSequence[] displayNames = new CharSequence[displays.length];
        for (int i = 0; i < displays.length; i++) displayNames[i] = displays[i].getName();
        if (mDisplayPicker != null && mDisplayPicker.isShowing()) return;
        mDisplayPicker = new AlertDialog.Builder(mActivity)
            .setTitle(com.termux.R.string.action_external_display)
            .setItems(displayNames, (dialog, which) -> showOnDisplay(displays[which]))
            .show();
    }

    public int getPresentingDisplayId() {
        return mState.getPresentingDisplayId();
    }

    /** Presents again on {@code displayId} after the activity was recreated, if it still exists. */
    public void restorePresenting(int displayId) {
        if (isPresenting()) return;
        Display display = mDisplayManager.getDisplay(displayId);
        if (display != null && display.isValid()) showOnDisplay(display);
    }

    public void stopPresenting() {
        mConsumedKeys.clear();
        cancelMouseInput();
        mTouchpadGesture.cancel();
        TerminalPresentation presentation = mPresentation;
        mPresentation = null;
        mPresentationDisplayName = null;
        boolean wasPresenting = mState.isPresenting();
        mState.stopPresenting();
        if (presentation != null) presentation.dismiss();
        if (wasPresenting) notifyPresentationState();
    }

    public void toggle() {
        if (isPresenting()) stopPresenting(); else startPresenting();
    }

    public void onSessionChanged(TerminalSession session) {
        if (session != mSession) {
            cancelMouseInput();
            mTouchpadGesture.cancel();
        }
        mSession = session;
        if (mPresentation != null) mPresentation.attachSession(session);
    }

    public void onScreenUpdated() {
        if (mPresentation != null) mPresentation.onScreenUpdated();
    }

    public void increaseTextSize() {
        mUserTextSize = true;
        applyTextSize(mState.increaseTextSize());
    }

    public void decreaseTextSize() {
        mUserTextSize = true;
        applyTextSize(mState.decreaseTextSize());
    }

    public void setTypeface(Typeface typeface) {
        if (typeface == null) return;
        mTypeface = typeface;
        if (mPresentation != null) mPresentation.setTypeface(typeface);
    }

    public void invalidate() {
        if (mPresentation != null) mPresentation.invalidateTerminalView();
    }

    @Override
    public void onDisplayAdded(int displayId) {
        refreshDisplays(true);
    }

    @Override
    public void onDisplayRemoved(int displayId) {
        refreshDisplays(true);
    }

    @Override
    public void onDisplayChanged(int displayId) {
        refreshDisplays(true);
        if (mState.isPresenting() && mState.getPresentingDisplayId() == displayId) {
            Display display = mDisplayManager.getDisplay(displayId);
            if (display != null) mPresentationDisplayName = display.getName();
            notifyPresentationState();
        }
    }

    private void showOnDisplay(Display display) {
        if (display == null || !display.isValid() || mActivity.isFinishing() || mActivity.isDestroyed()) return;
        Display[] currentDisplays = getPresentationDisplays();
        updateStateDisplays(currentDisplays);
        if (!mState.startPresenting(display.getDisplayId())) {
            refreshDisplays(true);
            return;
        }

        try {
            DisplayMetrics metrics = mActivity.createDisplayContext(display).getResources().getDisplayMetrics();
            if (!mUserTextSize) mState.setTextSize(Math.round(14 * metrics.scaledDensity));
            TerminalPresentation presentation = new TerminalPresentation(mActivity, display, mSession,
                mTypeface, mState.getTextSize(), mOnGridSizeChanged, isDesktopMode(), mDesktopHost, mDesktopFileHost);
            presentation.setOnDismissListener(dialog -> onPresentationDismissed(presentation));
            presentation.show();
            mPresentation = presentation;
            mPresentationDisplayName = display.getName();
            notifyPresentationState();
        } catch (WindowManager.InvalidDisplayException | WindowManager.BadTokenException e) {
            mState.stopPresenting();
            refreshDisplays(true);
            if (mListener != null) mListener.onPresentationStartFailed();
        }
    }

    private void applyTextSize(int textSize) {
        if (mPresentation != null) mPresentation.setTextSize(textSize);
    }

    private void onPresentationDismissed(TerminalPresentation dismissedPresentation) {
        if (mPresentation != dismissedPresentation) return;
        cancelMouseInput();
        mTouchpadGesture.cancel();
        mPresentation = null;
        mPresentationDisplayName = null;
        boolean wasPresenting = mState.isPresenting();
        mState.stopPresenting();
        if (wasPresenting) notifyPresentationState();
    }

    private void refreshDisplays(boolean notify) {
        boolean wasAvailable = mState.hasExternalDisplay();
        boolean wasPresenting = mState.isPresenting();
        updateStateDisplays(getPresentationDisplays());

        if (wasPresenting && !mState.isPresenting()) {
            cancelMouseInput();
            mTouchpadGesture.cancel();
            TerminalPresentation presentation = mPresentation;
            mPresentation = null;
            mPresentationDisplayName = null;
            if (presentation != null) presentation.dismiss();
            if (notify) notifyPresentationState();
        }
        if (notify && wasAvailable != mState.hasExternalDisplay()) notifyAvailability();
    }

    private Display[] getPresentationDisplays() {
        Display[] displays = mDisplayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION);
        return displays == null ? new Display[0] : displays;
    }

    private void updateStateDisplays(Display[] displays) {
        int[] displayIds = new int[displays.length];
        for (int i = 0; i < displays.length; i++) displayIds[i] = displays[i].getDisplayId();
        mState.setAvailableDisplayIds(displayIds);
    }

    private Display findDisplay(Display[] displays, int displayId) {
        for (Display display : displays) {
            if (display.getDisplayId() == displayId) return display;
        }
        return displays[0];
    }

    private void notifyAvailability() {
        if (mListener != null)
            mListener.onExternalDisplayAvailabilityChanged(mState.hasExternalDisplay());
    }

    private void notifyPresentationState() {
        if (mListener != null)
            mListener.onPresentationStateChanged(mState.isPresenting(), mPresentationDisplayName);
    }
}
