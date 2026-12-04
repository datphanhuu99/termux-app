package com.termux.app.home;

import android.app.Application;
import android.content.Intent;
import android.view.View;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class HomeLaunchTest {
    @Before
    public void initializeProperties() {
        TermuxAppSharedProperties.init(RuntimeEnvironment.getApplication());
    }

    @Test
    public void launcherShowsHomeAndHidesTerminal() {
        assertLaunchScreen(Intent.ACTION_MAIN, false, View.VISIBLE, View.GONE);
    }

    @Test
    public void launcherCanSkipHome() {
        assertLaunchScreen(Intent.ACTION_MAIN, true, View.GONE, View.VISIBLE);
    }

    @Test
    public void newSessionShortcutShowsTerminalEvenWithHomeEnabled() {
        assertLaunchScreen(Intent.ACTION_RUN, false, View.GONE, View.VISIBLE);
    }

    @Test
    public void launcherReopensHomeFromAnExistingTerminalActivity() {
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_RUN)).create()) {
            controller.newIntent(new Intent(Intent.ACTION_MAIN));
            TermuxActivity activity = controller.get();
            assertEquals(View.VISIBLE, activity.findViewById(R.id.termux_home).getVisibility());
            assertEquals(View.GONE,
                activity.findViewById(R.id.activity_termux_root_relative_layout).getVisibility());
        }
    }

    private void assertLaunchScreen(String action, boolean skipHome, int homeVisibility,
                                    int terminalVisibility) {
        RecentSessions.preferences(RuntimeEnvironment.getApplication()).edit()
            .putBoolean(RecentSessions.KEY_SKIP_HOME, skipHome).apply();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(action)).create()) {
            TermuxActivity activity = controller.get();
            assertEquals(homeVisibility, activity.findViewById(R.id.termux_home).getVisibility());
            assertEquals(terminalVisibility,
                activity.findViewById(R.id.activity_termux_root_relative_layout).getVisibility());
        }
    }
}
