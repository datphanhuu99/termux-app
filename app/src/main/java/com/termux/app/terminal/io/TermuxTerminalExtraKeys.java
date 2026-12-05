package com.termux.app.terminal.io;

import android.content.res.ColorStateList;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.google.android.material.button.MaterialButton;
import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.extrakeys.ExtraKeysLayout;
import com.termux.app.extrakeys.ExtraKeysLayoutStore;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;
import com.termux.shared.termux.extrakeys.ExtraKeysConstants;
import com.termux.shared.termux.extrakeys.ExtraKeysInfo;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.termux.settings.properties.TermuxPropertyConstants;
import com.termux.shared.termux.settings.properties.TermuxSharedProperties;
import com.termux.shared.termux.terminal.io.TerminalExtraKeys;
import com.termux.view.TerminalView;

import org.json.JSONException;

public class TermuxTerminalExtraKeys extends TerminalExtraKeys {

    private ExtraKeysInfo mExtraKeysInfo;
    /** Encoded in-app layout that was last applied (null = termux.properties value used). */
    private String mAppliedCustomLayout;

    final TermuxActivity mActivity;
    final TermuxTerminalViewClient mTermuxTerminalViewClient;
    final TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    private static final Object GESTURE_BUTTON_TAG = new Object();
    private static final String LOG_TAG = "TermuxTerminalExtraKeys";

    public TermuxTerminalExtraKeys(TermuxActivity activity, @NonNull TerminalView terminalView,
                                   TermuxTerminalViewClient termuxTerminalViewClient,
                                   TermuxTerminalSessionActivityClient termuxTerminalSessionActivityClient) {
        super(terminalView);

        mActivity = activity;
        mTermuxTerminalViewClient = termuxTerminalViewClient;
        mTermuxTerminalSessionActivityClient = termuxTerminalSessionActivityClient;

        setExtraKeys();
    }


    /**
     * Set the terminal extra keys and style.
     */
    public void setExtraKeys() {
        mExtraKeysInfo = null;

        try {
            // The mMap stores the extra key and style string values while loading properties
            // Check {@link #getExtraKeysInternalPropertyValueFromValue(String)} and
            // {@link #getExtraKeysStyleInternalPropertyValueFromValue(String)}
            String extrakeys = (String) mActivity.getProperties().getInternalPropertyValue(TermuxPropertyConstants.KEY_EXTRA_KEYS, true);
            mAppliedCustomLayout = ExtraKeysLayoutStore.getEncoded(mActivity);
            extrakeys = mAppliedCustomLayout != null ? mAppliedCustomLayout
                : ExtraKeysLayoutStore.withToolbarActions(extrakeys).toString();
            String extraKeysStyle = (String) mActivity.getProperties().getInternalPropertyValue(TermuxPropertyConstants.KEY_EXTRA_KEYS_STYLE, true);

            ExtraKeysConstants.ExtraKeyDisplayMap extraKeyDisplayMap = ExtraKeysInfo.getCharDisplayMapForStyle(extraKeysStyle);
            if (ExtraKeysConstants.EXTRA_KEY_DISPLAY_MAPS.DEFAULT_CHAR_DISPLAY.equals(extraKeyDisplayMap) && !TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS_STYLE.equals(extraKeysStyle)) {
                Logger.logError(TermuxSharedProperties.LOG_TAG, "The style \"" + extraKeysStyle + "\" for the key \"" + TermuxPropertyConstants.KEY_EXTRA_KEYS_STYLE + "\" is invalid. Using default style instead.");
                extraKeysStyle = TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS_STYLE;
            }

            mExtraKeysInfo = new ExtraKeysInfo(extrakeys, extraKeysStyle, ExtraKeysConstants.CONTROL_CHARS_ALIASES);
        } catch (JSONException e) {
            Logger.showToast(mActivity, "Could not load and set the \"" + TermuxPropertyConstants.KEY_EXTRA_KEYS + "\" property from the properties file: " + e.toString(), true);
            Logger.logStackTraceWithMessage(LOG_TAG, "Could not load and set the \"" + TermuxPropertyConstants.KEY_EXTRA_KEYS + "\" property from the properties file: ", e);

            try {
                mExtraKeysInfo = new ExtraKeysInfo(TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS, TermuxPropertyConstants.DEFAULT_IVALUE_EXTRA_KEYS_STYLE, ExtraKeysConstants.CONTROL_CHARS_ALIASES);
            } catch (JSONException e2) {
                Logger.showToast(mActivity, "Can't create default extra keys",true);
                Logger.logStackTraceWithMessage(LOG_TAG, "Could create default extra keys: ", e);
                mExtraKeysInfo = null;
            }
        }
    }

    /** Whether the saved in-app layout differs from the one currently applied. */
    public boolean isCustomLayoutChanged() {
        return !TextUtils.equals(mAppliedCustomLayout, ExtraKeysLayoutStore.getEncoded(mActivity));
    }

    public ExtraKeysInfo getExtraKeysInfo() {
        return mExtraKeysInfo;
    }

    @Override
    public void configureExtraKeyButton(ExtraKeyButton buttonInfo, MaterialButton button) {
        if (buttonInfo.isMacro()) return;

        if (ExtraKeysLayout.ATTACH_KEY.equals(buttonInfo.getKey())) {
            setActionIcon(buttonInfo, button, R.drawable.ic_terminal_attachment, button.getTextColors());
            button.setContentDescription(mActivity.getString(R.string.attachment_pick));
        } else if (ExtraKeysLayout.GESTURE_KEY.equals(buttonInfo.getKey())) {
            ColorStateList tint = ContextCompat.getColorStateList(mActivity, R.color.terminal_navigation_gesture_tint);
            button.setTextColor(tint);
            setActionIcon(buttonInfo, button, R.drawable.ic_terminal_navigation_gestures, tint);
            button.setTag(GESTURE_BUTTON_TAG);
            updateNavigationGestureButton(button, mActivity.getTerminalView().isNavigationGestureEnabled());
        }
    }

    private void setActionIcon(ExtraKeyButton buttonInfo, MaterialButton button, int icon, ColorStateList tint) {
        if (buttonInfo.hasCustomDisplay()) return;
        button.setText("");
        button.setIconResource(icon);
        button.setIconTint(tint);
        button.setIconPadding(0);
        button.setIconGravity(MaterialButton.ICON_GRAVITY_TEXT_START);
    }

    public void setNavigationGestureEnabled(boolean enabled) {
        mActivity.getTerminalView().setNavigationGestureEnabled(enabled);
        ExtraKeysView extraKeysView = mActivity.getExtraKeysView();
        if (extraKeysView == null) return;
        for (int i = 0; i < extraKeysView.getChildCount(); i++) {
            View button = extraKeysView.getChildAt(i);
            if (button.getTag() == GESTURE_BUTTON_TAG) updateNavigationGestureButton(button, enabled);
        }
    }

    private void updateNavigationGestureButton(View button, boolean enabled) {
        button.setSelected(enabled);
        button.setContentDescription(mActivity.getString(enabled
            ? R.string.action_disable_navigation_gestures : R.string.action_enable_navigation_gestures));
    }

    @Override
    public void onTerminalExtraKeyButtonClick(View view, String key, boolean ctrlDown, boolean altDown, boolean shiftDown, boolean fnDown) {
        if (ExtraKeysLayout.ATTACH_KEY.equals(key)) {
            mActivity.getAttachments().pick();
        } else if (ExtraKeysLayout.GESTURE_KEY.equals(key)) {
            setNavigationGestureEnabled(!mActivity.getTerminalView().isNavigationGestureEnabled());
        } else if ("MENU".equals(key)) {
            TermuxConfigMenu.show(mActivity, view);
        } else if ("KEYBOARD".equals(key)) {
            if(mTermuxTerminalViewClient != null)
                mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
        } else if ("DRAWER".equals(key)) {
            // Keep the legacy key name for existing extra-keys configurations.
            mTermuxTerminalViewClient.getActivity().showQuickSessions();
        } else if ("PASTE".equals(key)) {
            if(mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onPasteTextFromClipboard(null);
        }  else if ("SCROLL".equals(key)) {
            TerminalView terminalView = mTermuxTerminalViewClient.getActivity().getTerminalView();
            if (terminalView != null && terminalView.mEmulator != null)
                terminalView.mEmulator.toggleAutoScrollDisabled();
        } else {
            super.onTerminalExtraKeyButtonClick(view, key, ctrlDown, altDown, shiftDown, fnDown);
        }
    }

}
