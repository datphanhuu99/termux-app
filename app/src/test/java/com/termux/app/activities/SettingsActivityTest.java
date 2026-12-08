package com.termux.app.activities;

import android.app.Application;
import android.content.Context;
import android.os.Looper;

import androidx.preference.ListPreference;
import androidx.preference.Preference;

import com.termux.R;
import com.termux.app.fragments.settings.termux.ExternalDisplayPreferencesFragment;
import com.termux.shared.android.PackageUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class, shadows = SettingsActivityTest.SigningDigestShadow.class)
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
    public void playStoreBuildHidesDonate() throws InterruptedException {
        assertDonateVisibility(TermuxConstants.APK_RELEASE_GOOGLE_PLAYSTORE_SIGNING_CERTIFICATE_SHA256_DIGEST, false);
    }

    @Test
    public void githubBuildShowsDonate() throws InterruptedException {
        assertDonateVisibility(TermuxConstants.APK_RELEASE_GITHUB_SIGNING_CERTIFICATE_SHA256_DIGEST, true);
    }

    @Test
    public void unavailableSigningDigestHidesDonate() throws InterruptedException {
        assertDonateVisibility(null, false);
    }

    private void assertDonateVisibility(String digest, boolean visible) throws InterruptedException {
        SigningDigestShadow.digest = digest;
        SigningDigestShadow.lookups.clear();
        try (ActivityController<SettingsActivity> controller = Robolectric.buildActivity(SettingsActivity.class)) {
            SettingsActivity activity = controller.setup().get();
            activity.getSupportFragmentManager().executePendingTransactions();
            SettingsActivity.RootPreferencesFragment fragment =
                (SettingsActivity.RootPreferencesFragment) activity.getSupportFragmentManager().findFragmentById(R.id.settings);
            assertNotNull(fragment);
            Preference donate = fragment.findPreference("donate");
            assertNotNull(donate);

            Thread worker = SigningDigestShadow.lookups.poll(5, TimeUnit.SECONDS);
            assertNotNull("Settings did not look up the signing digest", worker);
            worker.join(5000);
            assertFalse("Settings worker did not finish", worker.isAlive());
            shadowOf(Looper.getMainLooper()).idle();

            assertEquals(visible, donate.isVisible());
        }
    }

    @Implements(value = PackageUtils.class, isInAndroidSdk = false)
    public static class SigningDigestShadow {
        private static final ArrayBlockingQueue<Thread> lookups = new ArrayBlockingQueue<>(1);
        private static volatile String digest;

        @Implementation
        protected static String getSigningCertificateSHA256DigestForPackage(Context context) {
            lookups.add(Thread.currentThread());
            return digest;
        }
    }
}
