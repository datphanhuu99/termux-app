package com.termux.app.activities;

import android.app.Application;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.fragments.settings.termux.ExternalDisplayPreferencesFragment;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class SettingsActivityTest {

    @Test
    public void castingModeIsVisibleAndPersists() {
        try (ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class)) {
            SettingsActivity activity = controller.setup().get();
            ExternalDisplayPreferencesFragment fragment = new ExternalDisplayPreferencesFragment();
            activity.getSupportFragmentManager().beginTransaction()
                .replace(R.id.settings, fragment).commitNow();

            ListPreference mode = fragment.findPreference("cast_mode");
            assertNotNull(mode);
            assertTrue(mode.isVisible());
            assertEquals("desktop", mode.getValue());
            mode.setValue("terminal");
            assertEquals("terminal", TermuxAppSharedPreferences.build(activity).getCastMode());

            ExternalDisplayPreferencesFragment reopened = new ExternalDisplayPreferencesFragment();
            activity.getSupportFragmentManager().beginTransaction()
                .replace(R.id.settings, reopened).commitNow();
            ListPreference savedMode = reopened.findPreference("cast_mode");
            assertNotNull(savedMode);
            assertEquals("terminal", savedMode.getValue());
        }
    }

    @Test
    public void licensesEntryIsVisible() {
        try (ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class)) {
            SettingsActivity activity = controller.setup().get();
            activity.getSupportFragmentManager().executePendingTransactions();
            SettingsActivity.RootPreferencesFragment fragment =
                (SettingsActivity.RootPreferencesFragment) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
            assertNotNull(fragment);
            Preference licenses = fragment.findPreference("licenses");
            assertNotNull(licenses);
            assertTrue(licenses.isVisible());
            assertNull(fragment.findPreference("donate"));
        }
    }

    @Test
    public void runtimePackageDiffersFromSourceNamespace() {
        assertEquals("com.dterm.app", TermuxConstants.TERMUX_PACKAGE_NAME);
        assertEquals("/data/data/com.dterm.app/files/usr", TermuxConstants.TERMUX_PREFIX_DIR_PATH);
        assertEquals("com.termux.app.TermuxActivity", TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY_NAME);
        assertEquals(com.termux.app.TermuxActivity.class.getName(), TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY_NAME);
    }
}
