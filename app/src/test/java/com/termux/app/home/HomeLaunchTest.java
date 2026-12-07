package com.termux.app.home;

import android.app.AlertDialog;
import android.app.Application;
import android.app.Dialog;
import android.content.ComponentName;
import android.content.Intent;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;

import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.shell.TermuxShellManager;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.ArrayList;
import java.util.Collections;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, application = Application.class)
public class HomeLaunchTest {
    @Before
    public void initializeProperties() {
        TermuxAppSharedProperties.init(RuntimeEnvironment.getApplication());
    }

    @Test
    public void terminalMenuSwitchesToUnreadSessionAndClearsItsActivity() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            TerminalSession first = service.createTermuxSession(null, null, null, "/", true,
                "First shell").getTerminalSession();
            TerminalSession second = service.createTermuxSession(null, null, null, "/", true,
                "Second shell").getTerminalSession();
            bind(activity, service);
            activity.openSession(first);
            activity.getTermuxTerminalSessionClient().onTextChanged(second);

            assertTrue(activity.findViewById(R.id.terminal_menu_button).performClick());
            Dialog sheet = ShadowDialog.getLatestDialog();
            assertTrue(sheet.isShowing());
            ArrayList<View> rows = new ArrayList<>();
            int status = second.isRunning() ? R.string.status_home_running : R.string.terminal_menu_session_ended;
            String description = activity.getString(R.string.terminal_menu_session_description,
                "Second shell", activity.getString(R.string.quick_sessions_device), activity.getString(status));
            sheet.getWindow().getDecorView().findViewsWithText(rows, description,
                View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
            assertEquals(1, rows.size());
            View sessionCard = rows.get(0);
            assertEquals(activity.getString(R.string.terminal_menu_session_activity),
                ViewCompat.getStateDescription(sessionCard));
            findHomeText(sessionCard, "● Second shell");
            assertTrue(sessionCard.performClick());

            assertSame(second, activity.getCurrentSession());
            assertFalse(service.hasSessionActivity(second));
            assertFalse(sheet.isShowing());

            activity.getTermuxTerminalSessionClient().closeSession(second);
            assertEquals(1, service.getTermuxSessionsSize());
            assertSame(first, activity.getCurrentSession());
        } finally {
            service.getTermuxSessions().clear();
        }
    }

    @Test
    public void quickSessionCloseConfirmsBeforeClosingRunningSession() {
        verifyQuickSessionClose(true);
    }

    @Test
    public void quickSessionCloseRemovesEndedSessionWithoutConfirmation() {
        verifyQuickSessionClose(false);
    }

    private void verifyQuickSessionClose(boolean running) {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        Application application = RuntimeEnvironment.getApplication();
        Intent binding = new Intent(application, TermuxService.class);
        shadowOf(application).setComponentNameAndServiceForBindService(binding.getComponent(), service.onBind(binding));
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            TerminalSession first = service.createTermuxSession(null, null, null, "/", true,
                "First shell").getTerminalSession();
            TerminalSession target = service.createTermuxSession(null, null, null, "/", true,
                "Target shell").getTerminalSession();
            // Model the process state without starting a native shell in Robolectric.
            ReflectionHelpers.setField(target, "mShellPid", running ? 0 : -1);
            shadowOf(Looper.getMainLooper()).idle();
            activity.openSession(first);
            activity.showQuickSessions();
            Dialog sheet = ShadowDialog.getLatestDialog();
            assertTrue(sheet.isShowing());
            String description = activity.getString(R.string.quick_sessions_close_for, "Target shell");
            assertTrue(findCloseButton(sheet, description).performClick());

            if (running) {
                AlertDialog confirmation = ShadowAlertDialog.getLatestAlertDialog();
                assertNotNull(confirmation);
                assertTrue(confirmation.isShowing());
                assertEquals(1, service.getIndexOfSession(target));
                assertTrue(confirmation.getButton(Dialog.BUTTON_NEGATIVE).performClick());
                shadowOf(Looper.getMainLooper()).idle();
                assertFalse(confirmation.isShowing());
                assertTrue(target.isRunning());
                assertEquals(1, service.getIndexOfSession(target));
                assertTrue(sheet.isShowing());

                assertTrue(findCloseButton(sheet, description).performClick());
                confirmation = ShadowAlertDialog.getLatestAlertDialog();
                assertTrue(confirmation.isShowing());
                assertTrue(confirmation.getButton(Dialog.BUTTON_POSITIVE).performClick());
                shadowOf(Looper.getMainLooper()).idle();
            } else {
                assertSame(sheet, ShadowDialog.getLatestDialog());
            }
            assertEquals(-1, service.getIndexOfSession(target));
            assertSame(first, activity.getCurrentSession());
        } finally {
            service.getTermuxSessions().clear();
        }
    }

    private View findCloseButton(Dialog sheet, String description) {
        ArrayList<View> matches = new ArrayList<>();
        sheet.getWindow().getDecorView().findViewsWithText(matches, description,
            View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION);
        assertEquals(1, matches.size());
        return matches.get(0);
    }

    @Test
    public void keepScreenOnShowsStatusPillUntilDisabled() {
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_RUN)).create()) {
            TermuxActivity activity = controller.get();
            // Robolectric's input manager cannot register the casting listener in onStart.
            activity.onResume();
            View statusArea = activity.findViewById(R.id.terminal_status_scroll);
            LinearLayout pills = statusArea.findViewById(R.id.terminal_status_pills);
            assertEquals(View.GONE, statusArea.getVisibility());

            activity.toggleKeepScreenOn();

            assertEquals(View.VISIBLE, statusArea.getVisibility());
            assertEquals(1, pills.getChildCount());
            findHomeText(pills, activity.getString(R.string.action_toggle_keep_screen_on));

            activity.toggleKeepScreenOn();

            assertEquals(View.GONE, statusArea.getVisibility());
            assertEquals(0, pills.getChildCount());
        }
    }

    @Test
    public void terminalBackExitsBlankScreenBeforeTheKeyboardHandlesIt() {
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_RUN)).create()) {
            TermuxActivity activity = controller.get();
            // Robolectric's input manager cannot register the casting listener in onStart.
            activity.onResume();
            activity.enterBlankScreen();
            assertTrue(activity.isScreenBlank());

            assertTrue(activity.getTerminalView().onKeyPreIme(KeyEvent.KEYCODE_BACK,
                new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK)));
            assertTrue(activity.isScreenBlank());
            assertTrue(activity.getTerminalView().onKeyPreIme(KeyEvent.KEYCODE_BACK,
                new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK)));
            assertFalse(activity.isScreenBlank());
            assertFalse(activity.isShowingHome());
        }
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
    public void skipHomeReopensSelectedSessionInsteadOfNewestSession() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            TerminalSession selected = service.createTermuxSession(null, null, null, "/", true,
                "Selected shell").getTerminalSession();
            service.createTermuxSession(null, null, null, "/", true, "Newer shell");
            bind(activity, service);
            clickHomeText(activity, "Selected shell");
            activity.showHome();
            RecentSessions.preferences(activity).edit().putBoolean(RecentSessions.KEY_SKIP_HOME, true).apply();

            controller.newIntent(new Intent(Intent.ACTION_MAIN));

            assertSame(selected, activity.getCurrentSession());
            assertEquals(View.GONE, activity.findViewById(R.id.termux_home).getVisibility());
            assertEquals(2, service.getTermuxSessionsSize());
        } finally {
            service.getTermuxSessions().clear();
        }
    }

    @Test
    public void newSessionShortcutShowsTerminalEvenWithHomeEnabled() {
        assertLaunchScreen(Intent.ACTION_RUN, false, View.GONE, View.VISIBLE);
    }

    @Test
    public void argumentlessCommandIsNotListedAsALocalShellOrAddedToHistory() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            TermuxSession command = service.createTermuxSession("/system/bin/true", null, null, "/", false,
                "One-off command");
            bind(activity, service);

            assertFalse(TermuxHomeView.isLocalShell(command));
            activity.openSession(command.getTerminalSession());
            assertTrue(RecentSessions.load(activity).isEmpty());
        } finally {
            service.getTermuxSessions().clear();
        }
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

    @Test
    public void homeCanResumeACommandSessionWithoutASavedHost() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TerminalSession session = service.createTermuxSession("/system/bin/sh",
                new String[]{"-c", "true"}, null, "/", false, "SFTP").getTerminalSession();
            assertNotNull(session);

            TermuxActivity activity = controller.get();
            Intent binding = new Intent(activity, TermuxService.class);
            activity.onServiceConnected(new ComponentName(activity, TermuxService.class),
                service.onBind(binding));

            ArrayList<View> actions = new ArrayList<>();
            activity.findViewById(R.id.termux_home).findViewsWithText(
                actions, activity.getString(R.string.action_home_resume_terminal), View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, actions.size());
            assertTrue(actions.get(0).performClick());
            assertSame(session, activity.getCurrentSession());
            assertEquals(View.GONE, activity.findViewById(R.id.termux_home).getVisibility());
        } finally {
            service.getTermuxSessions().clear();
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

    @Test
    public void homeOpensRunningLocalSessionAndRecentHistoryKeepsItsNewName() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TerminalSession session = service.createTermuxSession(null, null, null, "/", true,
                "Local shell").getTerminalSession();
            TermuxActivity activity = controller.get();
            bind(activity, service);
            clickHomeText(activity, "Local shell");
            assertSame(session, activity.getCurrentSession());

            activity.getTermuxTerminalSessionClient().renameSession(session);
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            ArrayList<View> inputs = new ArrayList<>();
            dialog.getWindow().getDecorView().findViewsWithText(inputs, "Local shell", View.FIND_VIEWS_WITH_TEXT);
            assertEquals(1, inputs.size());
            EditText input = (EditText) inputs.get(0);
            input.setText("Renamed shell");
            input.onEditorAction(KeyEvent.KEYCODE_ENTER);

            assertEquals("Renamed shell", session.mSessionName);
            assertEquals("Renamed shell", RecentSessions.load(activity).get(0).name);
        } finally {
            service.getTermuxSessions().clear();
        }
    }

    @Test
    public void homeOpensTheExistingTerminalForAnActiveSavedHost() {
        TermuxShellManager.init(RuntimeEnvironment.getApplication());
        TermuxService service = Robolectric.buildService(TermuxService.class).create().get();
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            SshHost host = new SshHost("Saved host", "user", "example.org", 22, "", "work");
            SshHostStore.save(activity, Collections.singletonList(host));
            TerminalSession session = SshLauncher.createSession(service, "ssh:" + host.displayName(),
                SshCommandBuilder.connectScript(host));
            bind(activity, service);
            clickHomeText(activity, host.displayName());
            assertSame(session, activity.getCurrentSession());
            assertEquals(1, service.getTermuxSessionsSize());
            assertEquals(SshLauncher.hostKey(host), RecentSessions.load(activity).get(0).hostKey);
        } finally {
            service.getTermuxSessions().clear();
        }
    }

    private void bind(TermuxActivity activity, TermuxService service) {
        Intent binding = new Intent(activity, TermuxService.class);
        activity.onServiceConnected(new ComponentName(activity, TermuxService.class),
            service.onBind(binding));
    }

    @Test
    public void homeGroupsSshHistoryUnderItsSavedHost() {
        try (ActivityController<TermuxActivity> controller = Robolectric.buildActivity(
            TermuxActivity.class, new Intent(Intent.ACTION_MAIN)).create()) {
            TermuxActivity activity = controller.get();
            SshHost host = new SshHost("Work server", "user", "example.org", 22, "", "work");
            SshHostStore.save(activity, Collections.singletonList(host));
            RecentSessions.record(activity, new RecentSessions.Entry(
                "old-ssh", "Previous SSH shell", SshLauncher.hostKey(host), false));
            RecentSessions.record(activity, new RecentSessions.Entry(
                "old-local", "Previous local shell", "", false));
            TermuxHomeView home = activity.findViewById(R.id.termux_home);
            home.render(activity);

            View hostTitle = findHomeText(home, host.displayName());
            View hostCard = (View) hostTitle.getParent().getParent().getParent();
            findHomeText(hostCard, "Previous SSH shell");
            ArrayList<View> localMatches = new ArrayList<>();
            hostCard.findViewsWithText(localMatches, "Previous local shell", View.FIND_VIEWS_WITH_TEXT);
            assertTrue(localMatches.isEmpty());
            findHomeText(home, "Previous local shell");
        }
    }

    private void clickHomeText(TermuxActivity activity, String label) {
        View view = findHomeText(activity.findViewById(R.id.termux_home), label);
        while (!view.isClickable() && view.getParent() instanceof View) {
            view = (View) view.getParent();
        }
        assertTrue(view.performClick());
    }

    private View findHomeText(View root, String label) {
        ArrayList<View> matches = new ArrayList<>();
        root.findViewsWithText(matches, label, View.FIND_VIEWS_WITH_TEXT);
        assertEquals(1, matches.size());
        return matches.get(0);
    }
}
