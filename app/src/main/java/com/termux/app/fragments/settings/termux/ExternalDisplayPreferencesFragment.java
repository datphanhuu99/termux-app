package com.termux.app.fragments.settings.termux;

import android.os.Bundle;

import androidx.annotation.Keep;
import androidx.preference.PreferenceGroup;

import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_CAST_MODE;
import static com.termux.shared.termux.settings.preferences.TermuxPreferenceConstants.TERMUX_APP.KEY_KEEP_SCREEN_ON_WHILE_CASTING;

@Keep
public class ExternalDisplayPreferencesFragment extends TerminalViewPreferencesFragment {

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        super.onCreatePreferences(savedInstanceState, rootKey);
        PreferenceGroup viewPreferences = findPreference("view");
        if (viewPreferences == null) return;

        viewPreferences.setTitle(com.termux.R.string.settings_external_display);
        for (int i = 0; i < viewPreferences.getPreferenceCount(); i++) {
            String key = viewPreferences.getPreference(i).getKey();
            viewPreferences.getPreference(i).setVisible(
                KEY_KEEP_SCREEN_ON_WHILE_CASTING.equals(key) || KEY_CAST_MODE.equals(key));
        }
    }
}
