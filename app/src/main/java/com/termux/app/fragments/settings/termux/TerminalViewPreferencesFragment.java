package com.termux.app.fragments.settings.termux;

import android.content.Context;
import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.preference.PreferenceDataStore;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;

import com.termux.R;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_CAST_MODE;
import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_KEEP_SCREEN_ON;
import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_KEEP_SCREEN_ON_WHILE_CASTING;
import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERMINAL_AUTO_COPY;
import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_TERMINAL_CHAT_HIGHLIGHT;

@Keep
public class TerminalViewPreferencesFragment extends PreferenceFragmentCompat {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        Context context = getContext();
        if (context == null) return;

        PreferenceManager preferenceManager = getPreferenceManager();
        preferenceManager.setPreferenceDataStore(TerminalViewPreferencesDataStore.getInstance(context));

        setPreferencesFromResource(R.xml.termux_terminal_view_preferences, rootKey);
    }

}

class TerminalViewPreferencesDataStore extends PreferenceDataStore {

    private final Context mContext;
    private final TermuxAppSharedPreferences mPreferences;

    private static TerminalViewPreferencesDataStore mInstance;

    private TerminalViewPreferencesDataStore(Context context) {
        mContext = context;
        mPreferences = TermuxAppSharedPreferences.build(context, true);
    }

    public static synchronized TerminalViewPreferencesDataStore getInstance(Context context) {
        if (mInstance == null) {
            mInstance = new TerminalViewPreferencesDataStore(context);
        }
        return mInstance;
    }



    @Override
    public void putString(String key, String value) {
        if (mPreferences != null && KEY_CAST_MODE.equals(key)) mPreferences.setCastMode(value);
    }

    @Override
    public String getString(String key, String defValue) {
        return mPreferences != null && KEY_CAST_MODE.equals(key) ? mPreferences.getCastMode() : defValue;
    }

    @Override
    public void putBoolean(String key, boolean value) {
        if (mPreferences == null) return;
        if (key == null) return;

        switch (key) {
            case "terminal_margin_adjustment":
                mPreferences.setTerminalMarginAdjustment(value);
                break;
            case KEY_KEEP_SCREEN_ON:
                mPreferences.setKeepScreenOn(value);
                break;
            case KEY_KEEP_SCREEN_ON_WHILE_CASTING:
                mPreferences.setKeepScreenOnWhileCasting(value);
                break;
            case KEY_TERMINAL_AUTO_COPY:
                mPreferences.setAutoCopySelection(value);
                break;
            case KEY_TERMINAL_CHAT_HIGHLIGHT:
                mPreferences.setHighlightTerminalChat(value);
                break;
            default:
                break;
        }
    }

    @Override
    public boolean getBoolean(String key, boolean defValue) {
        if (mPreferences == null || key == null) return defValue;

        switch (key) {
            case "terminal_margin_adjustment":
                return mPreferences.isTerminalMarginAdjustmentEnabled();
            case KEY_KEEP_SCREEN_ON:
                return mPreferences.shouldKeepScreenOn();
            case KEY_KEEP_SCREEN_ON_WHILE_CASTING:
                return mPreferences.shouldKeepScreenOnWhileCasting();
            case KEY_TERMINAL_AUTO_COPY:
                return mPreferences.shouldAutoCopySelection();
            case KEY_TERMINAL_CHAT_HIGHLIGHT:
                return mPreferences.shouldHighlightTerminalChat();
            default:
                return false;
        }
    }

}
