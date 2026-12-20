package com.termux.app;

import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.IBinder;
import android.view.ContextMenu;
import android.view.ContextMenu.ContextMenuInfo;
import android.view.Gravity;
import android.view.Display;
import android.view.InputDevice;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.RelativeLayout;
import android.widget.Toast;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.api.file.FileReceiverActivity;
import com.termux.app.activities.SshHostsActivity;
import com.termux.app.attachment.TerminalAttachments;
import com.termux.app.lock.AppLock;
import com.termux.app.display.BlankScreen;
import com.termux.app.display.ExternalDisplayController;
import com.termux.app.display.DesktopHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.home.RecentSessions;
import com.termux.app.home.TermuxHomeView;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.terminal.QuickSessionSheet;
import com.termux.app.terminal.RemoteMuxTabsSheet;
import com.termux.app.terminal.TerminalSessionTabs;
import com.termux.app.terminal.TerminalStatusBar;
import com.termux.app.terminal.TermuxActivityRootView;
import com.termux.app.terminal.TermuxTerminalSessionActivityClient;
import com.termux.app.terminal.io.TermuxTerminalExtraKeys;
import com.termux.shared.activities.ReportActivity;
import com.termux.shared.activity.ActivityUtils;
import com.termux.shared.activity.media.AppCompatActivityUtils;
import com.termux.shared.data.IntentUtils;
import com.termux.shared.android.PermissionUtils;
import com.termux.shared.view.KeyboardUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.data.DataUtils;
import com.termux.shared.interact.ShareUtils;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_ACTIVITY;
import com.termux.app.activities.HelpActivity;
import com.termux.app.activities.SettingsActivity;
import com.termux.shared.termux.crash.TermuxCrashUtils;
import com.termux.shared.termux.settings.preferences.TermuxAppSharedPreferences;
import com.termux.app.terminal.io.TerminalToolbarViewPager;
import com.termux.app.terminal.TermuxTerminalViewClient;
import com.termux.shared.termux.extrakeys.ExtraKeysView;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxUtils;
import com.termux.shared.termux.settings.properties.TermuxAppSharedProperties;
import com.termux.shared.termux.theme.TermuxThemeUtils;
import com.termux.shared.theme.NightMode;
import com.termux.shared.view.ViewUtils;
import com.termux.terminal.TerminalSession;
import com.termux.terminal.TerminalSessionClient;
import com.termux.view.TerminalView;
import com.termux.view.TerminalViewClient;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.ImageViewCompat;
import androidx.viewpager.widget.ViewPager;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A terminal emulator activity.
 * <p/>
 * See
 * <ul>
 * <li>http://www.mongrel-phones.com.au/default/how_to_make_a_local_service_and_bind_to_it_in_android</li>
 * <li>https://code.google.com/p/android/issues/detail?id=6426</li>
 * </ul>
 * about memory leaks.
 */
public final class TermuxActivity extends AppCompatActivity implements ServiceConnection, DesktopHost, com.termux.app.display.DesktopFileHost {

    /**
     * The connection to the {@link TermuxService}. Requested in {@link #onCreate(Bundle)} with a call to
     * {@link #bindService(Intent, ServiceConnection, int)}, and obtained and stored in
     * {@link #onServiceConnected(ComponentName, IBinder)}.
     */
    TermuxService mTermuxService;

    /**
     * The {@link TerminalView} shown in  {@link TermuxActivity} that displays the terminal.
     */
    TerminalView mTerminalView;

    /**
     *  The {@link TerminalViewClient} interface implementation to allow for communication between
     *  {@link TerminalView} and {@link TermuxActivity}.
     */
    TermuxTerminalViewClient mTermuxTerminalViewClient;

    /**
     *  The {@link TerminalSessionClient} interface implementation to allow for communication between
     *  {@link TerminalSession} and {@link TermuxActivity}.
     */
    TermuxTerminalSessionActivityClient mTermuxTerminalSessionActivityClient;

    /**
     * Termux app shared preferences manager.
     */
    private TermuxAppSharedPreferences mPreferences;

    /**
     * Termux app SharedProperties loaded from termux.properties
     */
    private TermuxAppSharedProperties mProperties;

    /**
     * The root view of the {@link TermuxActivity}.
     */
    TermuxActivityRootView mTermuxActivityRootView;

    /**
     * The space at the bottom of {@link @mTermuxActivityRootView} of the {@link TermuxActivity}.
     */
    View mTermuxActivityBottomSpaceView;

    /**
     * The terminal extra keys view.
     */
    ExtraKeysView mExtraKeysView;

    /**
     * The client for the {@link #mExtraKeysView}.
     */
    TermuxTerminalExtraKeys mTermuxTerminalExtraKeys;

    /**
     * The {@link TermuxActivity} broadcast receiver for various things like terminal style configuration changes.
     */
    private final BroadcastReceiver mTermuxActivityBroadcastReceiver = new TermuxActivityBroadcastReceiver();

    /**
     * The last toast shown, used cancel current toast before showing new in {@link #showToast(String, boolean)}.
     */
    Toast mLastToast;

    /**
     * If between onResume() and onStop(). Note that only one session is in the foreground of the terminal view at the
     * time, so if the session causing a change is not in the foreground it should probably be treated as background.
     */
    private boolean mIsVisible;

    /**
     * If onResume() was called after onCreate().
     */
    private boolean mIsOnResumeAfterOnCreate = false;

    /**
     * If activity was restarted like due to call to {@link #recreate()} after receiving
     * {@link TERMUX_ACTIVITY#ACTION_RELOAD_STYLE}, system dark night mode was changed or activity
     * was killed by android.
     */
    private boolean mIsActivityRecreated = false;

    /** Display to present on again once the recreated activity is connected to the service. */
    private int mRestorePresentingDisplayId = Display.INVALID_DISPLAY;

    /**
     * The {@link TermuxActivity} is in an invalid state and must not be run.
     */
    private boolean mIsInvalidState;

    private int mNavBarHeight;

    private float mTerminalToolbarDefaultHeight;


    private static final int CONTEXT_MENU_SELECT_URL_ID = 0;
    private static final int CONTEXT_MENU_SHARE_TRANSCRIPT_ID = 1;
    private static final int CONTEXT_MENU_SHARE_SELECTED_TEXT = 10;
    private static final int CONTEXT_MENU_AUTOFILL_USERNAME = 11;
    private static final int CONTEXT_MENU_AUTOFILL_PASSWORD = 2;
    private static final int CONTEXT_MENU_RESET_TERMINAL_ID = 3;
    private static final int CONTEXT_MENU_KILL_PROCESS_ID = 4;
    private static final int CONTEXT_MENU_STYLING_ID = 5;
    private static final int CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON = 6;
    private static final int CONTEXT_MENU_HELP_ID = 7;
    private static final int CONTEXT_MENU_SETTINGS_ID = 8;
    private static final int CONTEXT_MENU_REPORT_ID = 9;
    private static final int CONTEXT_MENU_RECENT_CLIPBOARD_ID = 12;
    private static final int CONTEXT_MENU_EXTERNAL_DISPLAY_ID = 13;
    private static final RecentClipboard RECENT_CLIPBOARD = new RecentClipboard();

    private static final String ARG_TERMINAL_TOOLBAR_TEXT_INPUT = "terminal_toolbar_text_input";
    private static final String ARG_ACTIVITY_RECREATED = "activity_recreated";

    private static final int REQUEST_SSH_HOSTS = 900;

    private static final String ARG_SHOWING_HOME = "showing_home";
    private static final String ARG_NAVIGATION_GESTURES = "navigation_gestures";
    private static final String ARG_PRESENTING_DISPLAY_ID = "presenting_display_id";

    private static final String LOG_TAG = "TermuxActivity";

    private TermuxHomeView mHome;
    private QuickSessionSheet mQuickSessions;
    private RemoteMuxTabsSheet mRemoteMuxTabs;
    private boolean mKeyboardTogglePending;
    private boolean mSessionEdgeCandidate;
    private boolean mSessionEdgeConsumed;
    private float mSessionEdgeX;
    private float mSessionEdgeY;
    private static final long SESSION_TAB_ACTIVITY_DELAY_MS = 120;
    private boolean mSessionTabActivityRefreshPending;
    private final Runnable mRefreshSessionTabActivity = () -> {
        mSessionTabActivityRefreshPending = false;
        refreshSessionTabActivity();
    };

    private boolean mShowingHome;
    private boolean mPreparingSession;
    private Intent mPendingSshAction;
    private final TerminalAttachments attachments = new TerminalAttachments(this);

    private TerminalStatusBar mTerminalStatusBar;
    private final AppLock mAppLock = new AppLock(this, this::stopExternalDisplay);
    private com.termux.app.suggest.SuggestionBar mSuggestionBar;

    public com.termux.app.suggest.SuggestionBar getSuggestionBar() {
        return mSuggestionBar;
    }

    private ExternalDisplayController mExternalDisplayController;
    private BlankScreen mBlankScreen;
    private boolean mScreenPowerForeground;

    @Nullable
    public ExternalDisplayController getExternalDisplayController() {
        return mExternalDisplayController;
    }

    public AppLock getAppLock() {
        return mAppLock;
    }

    public TerminalAttachments getAttachments() {
        return attachments;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        CrashReporter.activity("TermuxActivity", "creating");
        Logger.logDebug(LOG_TAG, "onCreate");
        mIsOnResumeAfterOnCreate = true;
        attachments.restore(savedInstanceState);

        if (savedInstanceState != null) {
            mIsActivityRecreated = savedInstanceState.getBoolean(ARG_ACTIVITY_RECREATED, false);
            // Theme/locale/font scale changes recreate the activity; resume casting afterwards.
            mRestorePresentingDisplayId = savedInstanceState.getInt(ARG_PRESENTING_DISPLAY_ID, Display.INVALID_DISPLAY);
        }

        // Delete ReportInfo serialized object files from cache older than 14 days
        ReportActivity.deleteReportInfoFilesOlderThanXDays(this, 14, false);

        // Load Termux app SharedProperties from disk
        mProperties = TermuxAppSharedProperties.getProperties();
        reloadProperties();

        setActivityTheme();

        super.onCreate(savedInstanceState);
        com.termux.app.files.DownloadTransfer.showCompletions(this);

        setContentView(R.layout.activity_termux);
        mTerminalStatusBar = new TerminalStatusBar(this);

        // Load termux shared preferences
        // This will also fail if TermuxConstants.TERMUX_PACKAGE_NAME does not equal applicationId
        mPreferences = TermuxAppSharedPreferences.build(this, true);
        if (mPreferences == null) {
            // An AlertDialog should have shown to kill the app, so we don't continue running activity code
            mIsInvalidState = true;
            return;
        }

        setMargins();

        mTermuxActivityRootView = findViewById(R.id.activity_termux_root_view);
        mTermuxActivityRootView.setActivity(this);
        mTermuxActivityBottomSpaceView = findViewById(R.id.activity_termux_bottom_space_view);
        mTermuxActivityRootView.setOnApplyWindowInsetsListener(new TermuxActivityRootView.WindowInsetsListener());

        View content = findViewById(android.R.id.content);
        content.setOnApplyWindowInsetsListener((v, insets) -> {
            mNavBarHeight = insets.getSystemWindowInsetBottom();
            return insets;
        });

        if (mProperties.isUsingFullScreen()) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN);
        }

        // TMX-78: draw into the landscape cutout area (no black strip) and pad content away from the cutout.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            WindowManager.LayoutParams attributes = getWindow().getAttributes();
            attributes.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(attributes);
        }
        applyCutoutPadding(findViewById(R.id.termux_home));
        applyCutoutPadding(findViewById(R.id.activity_termux_root_relative_layout));

        setTermuxTerminalViewAndClients();

        mTerminalView.setNavigationGestureEnabled(savedInstanceState != null
            && mPreferences.shouldShowTerminalToolbar()
            && savedInstanceState.getBoolean(ARG_NAVIGATION_GESTURES));
        setTerminalToolbarView(savedInstanceState);

        setExternalDisplayViews();

        mHome = findViewById(R.id.termux_home);
        mQuickSessions = new QuickSessionSheet(this);
        mRemoteMuxTabs = new RemoteMuxTabsSheet(this);
        mSuggestionBar = new com.termux.app.suggest.SuggestionBar(this,
            findViewById(R.id.terminal_suggestions_scroll), findViewById(R.id.terminal_suggestions));
        findViewById(R.id.terminal_menu_button).setOnClickListener(v -> showQuickSessions());
        boolean showHome = savedInstanceState == null
            ? shouldShowHome(getIntent())
            : savedInstanceState.getBoolean(ARG_SHOWING_HOME);
        if (showHome) showHome();

        registerForContextMenu(mTerminalView);

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        try {
            // Start the {@link TermuxService} and make it run regardless of who is bound to it
            Intent serviceIntent = new Intent(this, TermuxService.class);
            startService(serviceIntent);

            // Attempt to bind to the service, this will call the {@link #onServiceConnected(ComponentName, IBinder)}
            // callback if it succeeds.
            if (!bindService(serviceIntent, this, 0))
                throw new RuntimeException("bindService() failed");
        } catch (Exception e) {
            Logger.logStackTraceWithMessage(LOG_TAG,"TermuxActivity failed to start TermuxService", e);
            Logger.showToast(this,
                getString(e.getMessage() != null && e.getMessage().contains("app is in background") ?
                    R.string.error_termux_service_start_failed_bg : R.string.error_termux_service_start_failed_general),
                true);
            mIsInvalidState = true;
            return;
        }

        // Send the {@link TermuxConstants#BROADCAST_TERMUX_OPENED} broadcast to notify apps that Termux
        // app has been opened.
        TermuxUtils.sendTermuxOpenedBroadcast(this);
    }

    @Override
    public void onStart() {
        super.onStart();

        Logger.logDebug(LOG_TAG, "onStart");

        if (mIsInvalidState) return;

        mIsVisible = true;

        if (mExternalDisplayController != null) mExternalDisplayController.onStart();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStart();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStart();

        if (mPreferences.isTerminalMarginAdjustmentEnabled())
            addTermuxActivityRootViewGlobalLayoutListener();

        registerTermuxActivityBroadcastReceiver();
    }

    @Override
    public void onResume() {
        super.onResume();

        Logger.logVerbose(LOG_TAG, "onResume");

        if (mIsInvalidState) return;

        mScreenPowerForeground = true;
        updateKeepScreenOn();
        mAppLock.onResume();
        if (mSuggestionBar != null) { mSuggestionBar.invalidate(); mSuggestionBar.update(); }

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onResume();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onResume();

        // Apply extra keys edited in ExtraKeysSettingsActivity
        if (mTermuxTerminalExtraKeys != null && mTermuxTerminalExtraKeys.isCustomLayoutChanged())
            reloadExtraKeys();

        // Check if a crash happened on last run of the app or if a plugin crashed and show a
        // notification with the crash details if it did
        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(this, LOG_TAG);

        if (mShowingHome) renderHome();
        else if (mTermuxService != null) mTermuxService.markSessionSeen(getCurrentSession());
        refreshSessionTabActivity();

        mIsOnResumeAfterOnCreate = false;
    }

    @Override
    protected void onPause() {
        if (mTerminalStatusBar != null) mTerminalStatusBar.dismissDetails();
        mScreenPowerForeground = false;
        updateKeepScreenOn();
        super.onPause();
    }

    @Override
    protected void onStop() {
        super.onStop();

        Logger.logDebug(LOG_TAG, "onStop");

        if (mIsInvalidState) return;

        exitBlankScreen();
        mAppLock.onStop();
        if (mExternalDisplayController != null) mExternalDisplayController.onStop();

        mIsVisible = false;
        mKeyboardTogglePending = false;
        if (mQuickSessions != null) mQuickSessions.dismiss();
        if (mRemoteMuxTabs != null) mRemoteMuxTabs.dismiss();

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onStop();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onStop();

        removeTermuxActivityRootViewGlobalLayoutListener();

        unregisterTermuxActivityBroadcastReceiver();
    }

    @Override
    public void onDestroy() {
        View tabs = findViewById(R.id.terminal_tabs_scroll);
        if (tabs != null) tabs.removeCallbacks(mRefreshSessionTabActivity);
        ExternalDisplayController controller = mExternalDisplayController;
        mExternalDisplayController = null;
        if (controller != null) controller.onDestroy();
        if (mQuickSessions != null) mQuickSessions.destroy();
        if (mRemoteMuxTabs != null) mRemoteMuxTabs.destroy();
        if (mSuggestionBar != null) mSuggestionBar.destroy();
        if (mTerminalStatusBar != null) mTerminalStatusBar.dismissDetails();
        super.onDestroy();

        Logger.logDebug(LOG_TAG, "onDestroy");

        if (mTermuxService != null) {
            // Do not leave service and session clients with references to activity.
            mTermuxService.unsetTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);
            mTermuxService = null;
        }

        try {
            unbindService(this);
        } catch (Exception e) {
            // ignore.
        }
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle savedInstanceState) {
        Logger.logVerbose(LOG_TAG, "onSaveInstanceState");

        super.onSaveInstanceState(savedInstanceState);
        saveTerminalToolbarTextInput(savedInstanceState);
        attachments.save(savedInstanceState);
        savedInstanceState.putBoolean(ARG_ACTIVITY_RECREATED, true);
        savedInstanceState.putBoolean(ARG_SHOWING_HOME, mShowingHome);
        if (mExternalDisplayController != null && mExternalDisplayController.isPresenting())
            savedInstanceState.putInt(ARG_PRESENTING_DISPLAY_ID, mExternalDisplayController.getPresentingDisplayId());
        if (mTerminalView != null) {
            savedInstanceState.putBoolean(ARG_NAVIGATION_GESTURES, mTerminalView.isNavigationGestureEnabled());
        }
    }

    /**
     * Part of the {@link ServiceConnection} interface. The service is bound with
     * {@link #bindService(Intent, ServiceConnection, int)} in {@link #onCreate(Bundle)} which will cause a call to this
     * callback method.
     */
    @Override
    public void onServiceConnected(ComponentName componentName, IBinder service) {
        Logger.logDebug(LOG_TAG, "onServiceConnected");

        if (isDestroyed() || isFinishing() || mIsInvalidState) return;
        mTermuxService = ((TermuxService.LocalBinder) service).service;

        final Intent intent = getIntent();
        setIntent(null);

        // Update the TerminalSession and TerminalEmulator clients before opening a session.
        mTermuxService.setTermuxTerminalSessionClient(mTermuxTerminalSessionActivityClient);

        if (mPendingSshAction != null) {
            Intent sshAction = mPendingSshAction;
            mPendingSshAction = null;
            launchSshAction(sshAction);
        } else if (mShowingHome) {
            renderHome();
        } else if (mIsVisible) {
            openTerminalFromIntent(intent, !mIsActivityRecreated);
        } else if (mTermuxService.isTermuxSessionsEmpty()) {
            finishActivityIfNotFinishing();
        }
        attachments.transferWhenConnected();
        if (mRestorePresentingDisplayId != Display.INVALID_DISPLAY && mExternalDisplayController != null) {
            mExternalDisplayController.restorePresenting(mRestorePresentingDisplayId);
            mRestorePresentingDisplayId = Display.INVALID_DISPLAY;
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (mIsInvalidState) return;
        if (shouldShowHome(intent)) {
            setIntent(null);
            showHome();
        } else if (mTermuxService == null) {
            setIntent(intent);
            showTerminal();
        } else {
            openTerminalFromIntent(intent, true);
        }
    }

    private boolean shouldShowHome(Intent intent) {
        return intent != null && Intent.ACTION_MAIN.equals(intent.getAction())
            && !RecentSessions.preferences(this).getBoolean(RecentSessions.KEY_SKIP_HOME, false);
    }

    private void openTerminalFromIntent(Intent intent, boolean allowNewSessionShortcut) {
        boolean failsafe = intent != null && intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_FAILSAFE_SESSION, false);
        if (allowNewSessionShortcut && intent != null && Intent.ACTION_RUN.equals(intent.getAction())) {
            createLocalSession(failsafe, null);
        } else {
            TerminalSession target = mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast();
            if (target != null) {
                openSession(target);
            } else {
                createLocalSession(failsafe, null);
            }
        }
    }

    public boolean isShowingHome() {
        return mShowingHome;
    }

    public void showHome() {
        CrashReporter.action("Show home");
        stopExternalDisplay();
        if (mQuickSessions != null) mQuickSessions.dismiss();
        if (mRemoteMuxTabs != null) mRemoteMuxTabs.dismiss();
        mShowingHome = true;
        mKeyboardTogglePending = false;
        mTermuxTerminalViewClient.onStop();
        mTerminalView.stopTextSelectionMode();
        KeyboardUtils.hideSoftKeyboard(this, mTerminalView);
        findViewById(R.id.activity_termux_root_relative_layout).setVisibility(View.GONE);
        mHome.setVisibility(View.VISIBLE);
        // TMX-78: the root fits system windows, so its cutout padding shows the root background; match Home.
        mTermuxActivityRootView.setBackgroundColor(ContextCompat.getColor(this, R.color.terminal_ui_surface));
        renderHome();
        mHome.scrollToTop();
    }

    @Override
    public void onConfigurationChanged(@NonNull android.content.res.Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        // TMX-78: orientation is a handled config change, so Home must re-layout itself on rotation.
        if (mShowingHome && mHome != null) renderHome();
    }

    private void renderHome() {
        long started = android.os.SystemClock.elapsedRealtime();
        mHome.render(this);
        CrashReporter.logSlowMainThreadWork("Render home", started);
    }

    private void showTerminal() {
        if (!mShowingHome) return;
        mShowingHome = false;
        mHome.setVisibility(View.GONE);
        mTermuxActivityRootView.setBackground(null);
        findViewById(R.id.activity_termux_root_relative_layout).setVisibility(View.VISIBLE);
        mTermuxTerminalViewClient.onResume();
        requestTerminalFocus();
    }

    public void resumeTerminal() {
        TerminalSession session = mTermuxTerminalSessionActivityClient.getCurrentStoredSessionOrLast();
        if (session != null) openSession(session);
    }

    public void openSession(TerminalSession session) {
        if (mTermuxService == null || mTermuxService.getIndexOfSession(session) < 0) return;
        CrashReporter.action("Select terminal session");
        boolean openedFromHome = mShowingHome;
        showTerminal();
        boolean alreadySelected = getCurrentSession() == session;
        mTermuxTerminalSessionActivityClient.setCurrentSession(session);
        if (openedFromHome && alreadySelected) onTerminalSessionSelected(session);
    }

    public void createLocalSession(boolean failsafe, String name) {
        CrashReporter.action("Create local session");
        prepareSession(() -> mTermuxTerminalSessionActivityClient.addNewSession(failsafe, name));
    }

    public void openSshHost(SshHost host) {
        TerminalSession live = TermuxHomeView.findRunningHost(mTermuxService, host);
        if (live != null) {
            openSession(live);
        } else {
            com.termux.app.ssh.SshSessionPicker.show(this, host, chosen -> {
                TerminalSession existing = TermuxHomeView.findRunningHost(mTermuxService, chosen);
                if (existing != null) openSession(existing);
                else runSshSession("ssh:" + chosen.displayName() + sessionSuffix(host, chosen),
                    SshCommandBuilder.connectScript(chosen));
            });
        }
    }

    private static String sessionSuffix(SshHost saved, SshHost chosen) {
        return saved.sessionName.equals(chosen.sessionName) ? "" : " [" + chosen.sessionName + "]";
    }

    private void launchSshAction(Intent data) {
        String name = data.getStringExtra(SshHostsActivity.EXTRA_SESSION_NAME);
        String script = data.getStringExtra(SshHostsActivity.EXTRA_SESSION_SCRIPT);
        if (name != null && script != null) runSshSession(name, script);
    }

    public void runSshSession(String name, String script) {
        CrashReporter.action("Start SSH session");
        prepareSession(() -> {
            if (!mTermuxTerminalSessionActivityClient.canAddSession()) return;
            TerminalSession created = SshLauncher.createSession(mTermuxService, name, script);
            if (created != null) {
                openSession(created);
            } else {
                showToast(getString(R.string.error_home_ssh_start), true);
            }
        });
    }

    private void prepareSession(Runnable action) {
        if (mTermuxService == null || mPreparingSession || isFinishing()) return;
        mPreparingSession = true;
        long started = android.os.SystemClock.elapsedRealtime();
        try {
            TermuxInstaller.setupBootstrapIfNeeded(this, () -> {
                mPreparingSession = false;
                com.termux.app.remote.RemoteToolsInstaller.ensure(this);
                if (mTermuxService != null && !isFinishing() && !isDestroyed()) action.run();
            }, () -> mPreparingSession = false);
        } catch (WindowManager.BadTokenException e) {
            mPreparingSession = false;
        } finally {
            CrashReporter.logSlowMainThreadWork("Prepare terminal session", started);
        }
    }

    /** Browse files of the current SSH host session, or local storage. */
    public void openFiles() {
        com.termux.app.files.FileBrowserActivity.open(this, mShowingHome ? null : getSshHost(getCurrentSession()));
    }

    /** The saved SSH host a terminal session is connected to, or null for local sessions. */
    @Nullable
    public SshHost getSshHost(@Nullable TerminalSession session) {
        if (mTermuxService == null || session == null) return null;
        com.termux.shared.termux.shell.command.runner.terminal.TermuxSession item =
            mTermuxService.getTermuxSessionForTerminalSession(session);
        return item == null ? null : com.termux.app.ssh.SshLauncher.sessionHost(this, item);
    }

    public void openSettings() {
        ActivityUtils.startActivity(this, new Intent(this, SettingsActivity.class));
    }

    public void openSshHosts(boolean addHost) {
        Intent intent = new Intent(this, SshHostsActivity.class);
        intent.putExtra(SshHostsActivity.EXTRA_ADD_HOST, addHost);
        startActivityForResult(intent, REQUEST_SSH_HOSTS);
    }

    public void onTerminalSessionSelected(TerminalSession session) {
        if (mSuggestionBar != null) mSuggestionBar.update();
        if (mShowingHome || mTermuxService == null) return;
        TerminalSessionTabs tabs = findViewById(R.id.terminal_tabs_scroll);
        if (!tabs.selectSession(session)) updateSessionTabs();
        mTermuxService.markSessionSeen(session);
        tabs.clearSessionActivity(session);
        requestTerminalFocus();
        mTermuxTerminalSessionActivityClient.setCurrentStoredSession();
        TermuxSession item = mTermuxService.getTermuxSessionForTerminalSession(session);
        if (item != null) {
            SshHost host = SshLauncher.sessionHost(this, item);
            if (host != null) {
                RecentSessions.record(this, new RecentSessions.Entry(session.mHandle, host.displayName(),
                    SshLauncher.hostKey(host), false));
            } else if (TermuxHomeView.isLocalShell(item)) {
                RecentSessions.record(this, new RecentSessions.Entry(session.mHandle,
                    TermuxHomeView.sessionName(this, session, mTermuxService.getIndexOfSession(session) + 1),
                    "", item.getExecutionCommand().isFailsafe));
            }
        }
        refreshQuickSessions();
    }

    public void showQuickSessions() {
        if (mQuickSessions != null) mQuickSessions.show();
    }

    private TermuxSession currentRunningTermuxSession() {
        TerminalSession terminal = getCurrentSession();
        return mTermuxService != null && terminal != null && terminal.isRunning()
            ? mTermuxService.getTermuxSessionForTerminalSession(terminal) : null;
    }

    public boolean hasRemoteMuxTabs() {
        return SshLauncher.isManagedSshSession(currentRunningTermuxSession());
    }

    public void showRemoteMuxTabs() {
        if (mRemoteMuxTabs != null) mRemoteMuxTabs.show(currentRunningTermuxSession());
    }

    /**
     * Give keyboard focus back to the phone TerminalView after a UI flow (sheet/dialog dismiss,
     * session switch, returning from home) so the IME stays connected to the terminal rather
     * than the DecorView. Leaves focus alone if another text input (toolbar EditText, dialog) owns it.
     */
    public void requestTerminalFocus() {
        if (mTerminalView == null) return;
        View focused = getCurrentFocus();
        if (!shouldRestoreTerminalFocus(mShowingHome, mAppLock != null && mAppLock.isLocked(),
            mTerminalView.isShown(), mTerminalView.hasFocus(), focused instanceof EditText)) return;
        if (!mTerminalView.requestFocus()) return;
        android.view.inputmethod.InputMethodManager imm =
            (android.view.inputmethod.InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null && imm.isActive()) imm.restartInput(mTerminalView);
    }

    static boolean shouldRestoreTerminalFocus(boolean showingHome, boolean locked, boolean terminalShown,
                                              boolean terminalHasFocus, boolean textInputFocused) {
        return !showingHome && !locked && terminalShown && !terminalHasFocus && !textInputFocused;
    }

    public void toggleTerminalKeyboard() {
        if (!mIsVisible || mShowingHome || mAppLock.isLocked()
            || isFinishing() || mTermuxTerminalViewClient == null) return;
        // A dialog dismissal can return before the terminal window regains IME focus.
        if (!hasWindowFocus()) {
            mKeyboardTogglePending = true;
            return;
        }
        mKeyboardTogglePending = false;
        mTermuxTerminalViewClient.onToggleSoftKeyboardRequest();
    }

    public void refreshQuickSessions() {
        if (mRemoteMuxTabs != null) mRemoteMuxTabs.onTerminalChanged();
        if (mTermuxTerminalExtraKeys != null) mTermuxTerminalExtraKeys.updateTabsButton(hasRemoteMuxTabs());
        if (mQuickSessions != null) mQuickSessions.refresh();
    }

    public boolean showSessionActions(TerminalSession session, int index) {
        return mTermuxTerminalSessionActivityClient.showSessionActions(session, index);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        if (mAppLock != null && !mAppLock.isLocked() && mExternalDisplayController != null
                && mExternalDisplayController.dispatchDesktopKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

    @Override
    public boolean dispatchGenericMotionEvent(MotionEvent event) {
        return dispatchCastMouseEvent(event) || super.dispatchGenericMotionEvent(event);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (!hasFocus && mExternalDisplayController != null) mExternalDisplayController.cancelMouseInput();
        if (hasFocus) requestTerminalFocus();
        if (hasFocus && mKeyboardTogglePending) {
            mTerminalView.post(() -> {
                if (mKeyboardTogglePending) toggleTerminalKeyboard();
            });
        }
    }

    private boolean dispatchCastMouseEvent(MotionEvent event) {
        ExternalDisplayController controller = mExternalDisplayController;
        if (controller == null || !controller.isPresenting() || !event.isFromSource(InputDevice.SOURCE_MOUSE))
            return false;
        if (mAppLock.isLocked() || mShowingHome || !mTerminalView.isShown()) {
            controller.cancelMouseInput();
            return false;
        }
        return controller.dispatchMouseEvent(event, mTerminalView);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (dispatchCastMouseEvent(event)) return true;
        if (mBlankScreen != null && mBlankScreen.onTouchEvent(event, this::cancelBlankScreenTouch)) return true;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (mExternalDisplayController != null) mExternalDisplayController.cancelMouseInput();
            mSessionEdgeConsumed = false;
            mSessionEdgeCandidate = false;
            if (!isScreenBlank() && mQuickSessions != null && mTermuxService != null && !mShowingHome && !mAppLock.isLocked()
                && (mExternalDisplayController == null || !mExternalDisplayController.isTouchpadEnabled())
                && !mTerminalView.isSelectingText()) {
                int[] location = new int[2];
                mTerminalView.getLocationOnScreen(location);
                WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(mTerminalView);
                int gestureInset = insets == null ? 0 : insets.getInsets(WindowInsetsCompat.Type.systemGestures()).right;
                float right = location[0] + mTerminalView.getWidth() - gestureInset;
                mSessionEdgeX = event.getRawX();
                mSessionEdgeY = event.getRawY();
                mSessionEdgeCandidate = mSessionEdgeX <= right && mSessionEdgeX >= right - sessionGestureDp(24)
                    && mSessionEdgeY >= location[1] && mSessionEdgeY < location[1] + mTerminalView.getHeight();
            }
        } else if (mSessionEdgeConsumed) {
            return true;
        } else if (mSessionEdgeCandidate && action == MotionEvent.ACTION_MOVE) {
            float inward = mSessionEdgeX - event.getRawX();
            float vertical = Math.abs(event.getRawY() - mSessionEdgeY);
            if (vertical > sessionGestureDp(20) && vertical > inward) {
                mSessionEdgeCandidate = false;
            } else if (inward >= sessionGestureDp(52) && inward > 2 * vertical) {
                mSessionEdgeCandidate = false;
                mSessionEdgeConsumed = true;
                MotionEvent cancel = MotionEvent.obtain(event);
                cancel.setAction(MotionEvent.ACTION_CANCEL);
                super.dispatchTouchEvent(cancel);
                cancel.recycle();
                mQuickSessions.show();
                return true;
            }
        } else if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_CANCEL
            || action == MotionEvent.ACTION_UP) {
            mSessionEdgeCandidate = false;
        }
        return super.dispatchTouchEvent(event);
    }

    private void cancelBlankScreenTouch(MotionEvent event) {
        super.dispatchTouchEvent(event);
    }

    private float sessionGestureDp(int dp) {
        return dp * getResources().getDisplayMetrics().density;
    }

    public void scheduleSessionTabActivityRefresh() {
        if (mSessionTabActivityRefreshPending) return;
        TerminalSessionTabs tabs = findViewById(R.id.terminal_tabs_scroll);
        mSessionTabActivityRefreshPending = tabs.postDelayed(
            mRefreshSessionTabActivity, SESSION_TAB_ACTIVITY_DELAY_MS);
    }

    private void refreshSessionTabActivity() {
        if (mTermuxService == null) return;
        TerminalSessionTabs tabs = findViewById(R.id.terminal_tabs_scroll);
        tabs.refreshSessionActivity(mTermuxService::hasSessionActivity);
    }

    private void updateSessionTabs() {
        if (mTermuxService == null) return;
        TerminalSessionTabs tabs = findViewById(R.id.terminal_tabs_scroll);
        tabs.render(mTermuxService.getTermuxSessions(), getCurrentSession(), this::openSession,
            this::showSessionActions);
        refreshSessionTabActivity();
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        Logger.logDebug(LOG_TAG, "onServiceDisconnected");

        // Respect being stopped from the {@link TermuxService} notification action.
        finishActivityIfNotFinishing();
    }




    private void reloadProperties() {
        mProperties.loadTermuxPropertiesFromDisk();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadProperties();
    }



    private void setActivityTheme() {
        // Update NightMode.APP_NIGHT_MODE
        TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());

        // Set activity night mode. If NightMode.SYSTEM is set, then android will automatically
        // trigger recreation of activity when uiMode/dark mode configuration is changed so that
        // day or night theme takes affect.
        AppCompatActivityUtils.setNightMode(this, NightMode.getAppNightMode().getName(), true);
    }

    private void setMargins() {
        RelativeLayout relativeLayout = findViewById(R.id.activity_termux_root_relative_layout);
        int marginHorizontal = mProperties.getTerminalMarginHorizontal();
        int marginVertical = mProperties.getTerminalMarginVertical();
        ViewUtils.setLayoutMarginsInDp(relativeLayout, marginHorizontal, marginVertical, marginHorizontal, marginVertical);
    }



    public void addTermuxActivityRootViewGlobalLayoutListener() {
        getTermuxActivityRootView().getViewTreeObserver().addOnGlobalLayoutListener(getTermuxActivityRootView());
    }

    public void removeTermuxActivityRootViewGlobalLayoutListener() {
        if (getTermuxActivityRootView() != null)
            getTermuxActivityRootView().getViewTreeObserver().removeOnGlobalLayoutListener(getTermuxActivityRootView());
    }



    private void setTermuxTerminalViewAndClients() {
        // Set termux terminal view and session clients
        mTermuxTerminalSessionActivityClient = new TermuxTerminalSessionActivityClient(this);
        mTermuxTerminalViewClient = new TermuxTerminalViewClient(this, mTermuxTerminalSessionActivityClient);

        // Set termux terminal view
        mTerminalView = findViewById(R.id.terminal_view);
        mTerminalView.setTerminalViewClient(mTermuxTerminalViewClient);

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onCreate();

        mExternalDisplayController = new ExternalDisplayController(this, mTerminalView.getTypeface(),
            () -> {
                if (mExternalDisplayController != null && mExternalDisplayController.isPresenting())
                    mTerminalView.onScreenUpdated();
            });

        mExternalDisplayController.setDesktopHost(this);
        mExternalDisplayController.setDesktopFileHost(this);
        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onCreate();
    }




    private void setTerminalToolbarView(Bundle savedInstanceState) {
        mTermuxTerminalExtraKeys = new TermuxTerminalExtraKeys(this, mTerminalView,
            mTermuxTerminalViewClient, mTermuxTerminalSessionActivityClient);

        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (mPreferences.shouldShowTerminalToolbar()) terminalToolbarViewPager.setVisibility(View.VISIBLE);

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        mTerminalToolbarDefaultHeight = layoutParams.height;

        setTerminalToolbarHeight();

        String savedTextInput = null;
        if (savedInstanceState != null)
            savedTextInput = savedInstanceState.getString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT);

        terminalToolbarViewPager.setAdapter(new TerminalToolbarViewPager.PageAdapter(this, savedTextInput));
        terminalToolbarViewPager.addOnPageChangeListener(new TerminalToolbarViewPager.OnPageChangeListener(this, terminalToolbarViewPager));
    }

    private void setTerminalToolbarHeight() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        ViewGroup.LayoutParams layoutParams = terminalToolbarViewPager.getLayoutParams();
        int rows = mTermuxTerminalExtraKeys.getExtraKeysInfo() == null
            ? 0 : mTermuxTerminalExtraKeys.getExtraKeysInfo().getMatrix().length;
        float rowHeight = mTerminalToolbarDefaultHeight * mProperties.getTerminalToolbarHeightScaleFactor();
        layoutParams.height = Math.round(rowHeight * rows);
        terminalToolbarViewPager.setLayoutParams(layoutParams);

        View suggestions = findViewById(R.id.terminal_suggestions_scroll);
        ViewGroup.LayoutParams suggestionParams = suggestions.getLayoutParams();
        suggestionParams.height = Math.round(rowHeight);
        suggestions.setLayoutParams(suggestionParams);
    }

    public void toggleTerminalToolbar() {
        final ViewPager terminalToolbarViewPager = getTerminalToolbarViewPager();
        if (terminalToolbarViewPager == null) return;

        final boolean showNow = mPreferences.toogleShowTerminalToolbar();
        Logger.showToast(this, (showNow ? getString(R.string.msg_enabling_terminal_toolbar) : getString(R.string.msg_disabling_terminal_toolbar)), true);
        terminalToolbarViewPager.setVisibility(showNow ? View.VISIBLE : View.GONE);
        if (!showNow) {
            mTermuxTerminalExtraKeys.setNavigationGestureEnabled(false);
        }
        if (showNow && isTerminalToolbarTextInputViewSelected()) {
            // Focus the text input view if just revealed.
            findViewById(R.id.terminal_toolbar_text_input).requestFocus();
        }
    }

    private void saveTerminalToolbarTextInput(Bundle savedInstanceState) {
        if (savedInstanceState == null) return;

        final EditText textInputView = findViewById(R.id.terminal_toolbar_text_input);
        if (textInputView != null) {
            String textInput = textInputView.getText().toString();
            if (!textInput.isEmpty()) savedInstanceState.putString(ARG_TERMINAL_TOOLBAR_TEXT_INPUT, textInput);
        }
    }




    private void setExternalDisplayViews() {
        ExternalDisplayController controller = mExternalDisplayController;
        if (controller == null) return;
        ImageButton castButton = findViewById(R.id.terminal_external_display_button);
        View bar = findViewById(R.id.external_display_bar);
        CheckBox touchpad = findViewById(R.id.external_display_touchpad);
        Button mode = findViewById(R.id.external_display_mode);
        mode.setOnClickListener(v -> controller.setDesktopMode(!controller.isDesktopMode()));
        touchpad.setOnCheckedChangeListener((view, checked) -> {
            controller.setTouchpadEnabled(checked);
            if (checked) mTerminalView.stopTextSelectionMode();
        });
        mTerminalView.setOnTouchListener(controller.getTouchpadGestureListener());
        castButton.setOnClickListener(v -> toggleExternalDisplay());
        findViewById(R.id.external_display_text_smaller).setOnClickListener(v -> {
            if (mExternalDisplayController != null) mExternalDisplayController.decreaseTextSize();
        });
        findViewById(R.id.external_display_text_larger).setOnClickListener(v -> {
            if (mExternalDisplayController != null) mExternalDisplayController.increaseTextSize();
        });
        findViewById(R.id.external_display_blank).setOnClickListener(v -> enterBlankScreen());
        findViewById(R.id.external_display_stop).setOnClickListener(v -> stopExternalDisplay());
        controller.setListener(new ExternalDisplayController.Listener() {
            @Override
            public void onPresentationStateChanged(boolean presenting, @Nullable String displayName) {
                if (mExternalDisplayController == null) return;
                if (!presenting) exitBlankScreen();
                updateKeepScreenOn();
                mTerminalView.setSizeOwner(!presenting);
                castButton.setContentDescription(getString(getExternalDisplayAction()));
                if (mQuickSessions != null) mQuickSessions.refreshExternalDisplayAction();
                int tint = presenting ? R.color.extra_keys_accent : R.color.terminal_home_text;
                ImageViewCompat.setImageTintList(castButton, ColorStateList.valueOf(ContextCompat.getColor(TermuxActivity.this, tint)));
                bar.setVisibility(presenting ? View.VISIBLE : View.GONE);
                mTerminalStatusBar.setCasting(presenting
                    ? getString(R.string.msg_external_display_casting, displayName) : null);
                touchpad.setChecked(controller.isTouchpadEnabled());
                mode.setText(controller.isDesktopMode() ? R.string.cast_terminal_button : R.string.cast_desktop);
            }

            @Override
            public void onPresentationStartFailed() {
                mTerminalStatusBar.showCastError(getString(R.string.terminal_status_cast_error_detail));
            }

            @Override
            public void onExternalDisplayAvailabilityChanged(boolean available) {
                // Keep the action available so it can explain how to connect a display.
            }
        });
    }

    public int getExternalDisplayAction() {
        return mExternalDisplayController != null && mExternalDisplayController.isPresenting()
            ? R.string.action_stop_external_display : R.string.action_external_display;
    }

    public void toggleExternalDisplay() {
        ExternalDisplayController controller = mExternalDisplayController;
        if (controller == null || mAppLock.isLocked() || isFinishing() || isDestroyed()) return;
        if (!controller.hasExternalDisplay() && !controller.isPresenting()) {
            mTerminalStatusBar.showCastError(getString(R.string.msg_no_external_display));
        } else {
            controller.toggle();
        }
    }

    private void stopExternalDisplay() {
        exitBlankScreen();
        if (mExternalDisplayController != null) mExternalDisplayController.stopPresenting();
    }




    @Override
    public void onBackPressed() {
        if (exitBlankScreen()) return;
        if (!mShowingHome) {
            showHome();
        } else {
            super.onBackPressed();
        }
    }

    public void finishActivityIfNotFinishing() {
        // prevent duplicate calls to finish() if called from multiple places
        if (!TermuxActivity.this.isFinishing()) {
            finish();
        }
    }

    /** Show a toast and dismiss the last one if still visible. */
    public void showToast(String text, boolean longDuration) {
        if (text == null || text.isEmpty()) return;
        if (mLastToast != null) mLastToast.cancel();
        mLastToast = Toast.makeText(TermuxActivity.this, text, longDuration ? Toast.LENGTH_LONG : Toast.LENGTH_SHORT);
        mLastToast.setGravity(Gravity.TOP, 0, 0);
        mLastToast.show();
    }



    @Override
    public void onCreateContextMenu(ContextMenu menu, View v, ContextMenuInfo menuInfo) {
        TerminalSession currentSession = getCurrentSession();
        if (currentSession == null) return;

        boolean autoFillEnabled = mTerminalView.isAutoFillEnabled();

        menu.add(Menu.NONE, CONTEXT_MENU_RECENT_CLIPBOARD_ID, Menu.NONE, R.string.recent_clipboard_title);
        menu.add(Menu.NONE, CONTEXT_MENU_SELECT_URL_ID, Menu.NONE, R.string.action_select_url);
        menu.add(Menu.NONE, CONTEXT_MENU_SHARE_TRANSCRIPT_ID, Menu.NONE, R.string.action_share_transcript);
        if (!DataUtils.isNullOrEmpty(mTerminalView.getStoredSelectedText()))
            menu.add(Menu.NONE, CONTEXT_MENU_SHARE_SELECTED_TEXT, Menu.NONE, R.string.action_share_selected_text);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_USERNAME, Menu.NONE, R.string.action_autofill_username);
        if (autoFillEnabled)
            menu.add(Menu.NONE, CONTEXT_MENU_AUTOFILL_PASSWORD, Menu.NONE, R.string.action_autofill_password);
        menu.add(Menu.NONE, CONTEXT_MENU_RESET_TERMINAL_ID, Menu.NONE, R.string.action_reset_terminal);
        menu.add(Menu.NONE, CONTEXT_MENU_KILL_PROCESS_ID, Menu.NONE, getResources().getString(R.string.action_kill_process, getCurrentSession().getPid())).setEnabled(currentSession.isRunning());
        menu.add(Menu.NONE, CONTEXT_MENU_STYLING_ID, Menu.NONE, R.string.action_style_terminal);
        ExternalDisplayController controller = mExternalDisplayController;
        if (controller != null) {
            menu.add(Menu.NONE, CONTEXT_MENU_EXTERNAL_DISPLAY_ID, Menu.NONE,
                controller.isPresenting() ? R.string.action_stop_external_display : R.string.action_external_display);
        }
        menu.add(Menu.NONE, CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON, Menu.NONE, R.string.action_toggle_keep_screen_on).setCheckable(true).setChecked(mPreferences.shouldKeepScreenOn());
        menu.add(Menu.NONE, CONTEXT_MENU_HELP_ID, Menu.NONE, R.string.action_open_help);
        menu.add(Menu.NONE, CONTEXT_MENU_SETTINGS_ID, Menu.NONE, R.string.action_open_settings);
        menu.add(Menu.NONE, CONTEXT_MENU_REPORT_ID, Menu.NONE, R.string.action_report_issue);
    }

    private void copyTerminalText(String text, String toast, boolean showCount) {
        if (text == null) return;
        String clipboardText = DataUtils.getTruncatedCommandOutput(text,
            DataUtils.TRANSACTION_SIZE_LIMIT_IN_BYTES, true, false, false);
        RECENT_CLIPBOARD.record(clipboardText);
        if (writeClipboard(clipboardText)) {
            if (toast != null && !toast.isEmpty()) Toast.makeText(this, toast, Toast.LENGTH_SHORT).show();
            else if (showCount) Toast.makeText(this,
                getString(R.string.msg_osc52_copied, clipboardText.length()), Toast.LENGTH_SHORT).show();
        } else {
            offerManualCopy(clipboardText);
        }
    }

    /** OSC 52 copy: same as {@link #copyTerminalText(String, String)} plus a short "copied (n chars)" toast. */
    public void copyTerminalTextFromOsc52(String text) {
        copyTerminalText(text, null, true);
    }

    public void copyTerminalText(String text, String toast) {
        copyTerminalText(text, toast, false);
    }

    /**
     * setPrimaryClip then read it back: some ROMs (ColorOS) silently drop background/automatic
     * writes or throw. Returns false if the write is known not to have landed.
     */
    private boolean writeClipboard(String text) {
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm == null) return false;
        try {
            cm.setPrimaryClip(android.content.ClipData.newPlainText(null, text));
        } catch (RuntimeException e) {
            Logger.logStackTraceWithMessage(LOG_TAG, "setPrimaryClip failed", e);
            return false;
        }
        boolean canRead = hasWindowFocus();
        CharSequence back = null;
        if (canRead) {
            try {
                android.content.ClipData clip = cm.getPrimaryClip();
                if (clip != null && clip.getItemCount() > 0) back = clip.getItemAt(0).coerceToText(this);
            } catch (RuntimeException ignored) {}
        }
        return RecentClipboard.landed(text, back, canRead);
    }

    /** Copy was blocked: let the user retry with a real tap (user gesture) and explain once how to allow it. */
    private void offerManualCopy(String text) {
        View anchor = findViewById(R.id.activity_termux_root_relative_layout);
        if (anchor == null) return;
        com.google.android.material.snackbar.Snackbar bar = com.google.android.material.snackbar.Snackbar
            .make(anchor, R.string.msg_clipboard_blocked, com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
            .setAction(R.string.action_tap_to_copy, v -> {
                if (writeClipboard(text)) Toast.makeText(this,
                    getString(R.string.msg_osc52_copied, text.length()), Toast.LENGTH_SHORT).show();
                else Toast.makeText(this, R.string.msg_clipboard_still_blocked, Toast.LENGTH_LONG).show();
            });
        bar.show();
        android.content.SharedPreferences prefs = getSharedPreferences("clipboard_hint", MODE_PRIVATE);
        if (!prefs.getBoolean("shown", false)) {
            prefs.edit().putBoolean("shown", true).apply();
            new androidx.appcompat.app.AlertDialog.Builder(this)
                .setMessage(R.string.msg_clipboard_blocked_hint)
                .setPositiveButton(android.R.string.ok, null)
                .show();
        }
    }

    public void showRecentClipboard() {
        List<String> entries = RECENT_CLIPBOARD.snapshot();
        AlertDialog.Builder dialog = new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.recent_clipboard_title)
            .setNegativeButton(android.R.string.cancel, null);
        if (entries.isEmpty()) {
            dialog.setMessage(R.string.recent_clipboard_empty);
        } else {
            CharSequence[] previews = new CharSequence[entries.size()];
            for (int i = 0; i < entries.size(); i++) {
                String text = entries.get(i);
                int end = text.offsetByCodePoints(0, Math.min(100, text.codePointCount(0, text.length())));
                previews[i] = text.substring(0, end).replace('\n', ' ').replace('\r', ' ')
                    + (end < text.length() ? "…" : "");
            }
            dialog.setItems(previews, (ignored, index) -> copyTerminalText(entries.get(index), null));
        }
        dialog.show();
    }

    /** Hook system menu to show context menu instead. */
    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        if (!mShowingHome) mTerminalView.showContextMenu();
        return false;
    }

    @Override
    public boolean onContextItemSelected(MenuItem item) {
        TerminalSession session = getCurrentSession();

        switch (item.getItemId()) {
            case CONTEXT_MENU_RECENT_CLIPBOARD_ID:
                showRecentClipboard();
                return true;
            case CONTEXT_MENU_SELECT_URL_ID:
                mTermuxTerminalViewClient.showUrlSelection();
                return true;
            case CONTEXT_MENU_SHARE_TRANSCRIPT_ID:
                mTermuxTerminalViewClient.shareSessionTranscript();
                return true;
            case CONTEXT_MENU_SHARE_SELECTED_TEXT:
                mTermuxTerminalViewClient.shareSelectedText();
                return true;
            case CONTEXT_MENU_AUTOFILL_USERNAME:
                mTerminalView.requestAutoFillUsername();
                return true;
            case CONTEXT_MENU_AUTOFILL_PASSWORD:
                mTerminalView.requestAutoFillPassword();
                return true;
            case CONTEXT_MENU_RESET_TERMINAL_ID:
                onResetTerminalSession(session);
                return true;
            case CONTEXT_MENU_KILL_PROCESS_ID:
                showKillSessionDialog(session);
                return true;
            case CONTEXT_MENU_EXTERNAL_DISPLAY_ID:
                toggleExternalDisplay();
                return true;
            case CONTEXT_MENU_STYLING_ID:
                showStylingDialog();
                return true;
            case CONTEXT_MENU_TOGGLE_KEEP_SCREEN_ON:
                toggleKeepScreenOn();
                return true;
            case CONTEXT_MENU_HELP_ID:
                ActivityUtils.startActivity(this, new Intent(this, HelpActivity.class));
                return true;
            case CONTEXT_MENU_SETTINGS_ID:
                openSettings();
                return true;
            case CONTEXT_MENU_REPORT_ID:
                mTermuxTerminalViewClient.reportIssueFromTranscript();
                return true;
            default:
                return super.onContextItemSelected(item);
        }
    }

    @Override
    public void onContextMenuClosed(Menu menu) {
        super.onContextMenuClosed(menu);
        // onContextMenuClosed() is triggered twice if back button is pressed to dismiss instead of tap for some reason
        mTerminalView.onContextMenuClosed(menu);
    }

    private void showKillSessionDialog(TerminalSession session) {
        if (session == null) return;

        final AlertDialog.Builder b = new AlertDialog.Builder(this);
        b.setIcon(android.R.drawable.ic_dialog_alert);
        b.setMessage(R.string.title_confirm_kill_process);
        b.setPositiveButton(android.R.string.yes, (dialog, id) -> {
            dialog.dismiss();
            session.finishIfRunning();
        });
        b.setNegativeButton(android.R.string.no, null);
        b.show();
    }

    private void onResetTerminalSession(TerminalSession session) {
        if (session != null) {
            session.reset();
            showToast(getResources().getString(R.string.msg_terminal_reset), true);

            if (mTermuxTerminalSessionActivityClient != null)
                mTermuxTerminalSessionActivityClient.onResetTerminalSession();
        }
    }

    private void showStylingDialog() {
        Intent stylingIntent = new Intent();
        stylingIntent.setClassName(TermuxConstants.TERMUX_STYLING_PACKAGE_NAME, TermuxConstants.TERMUX_STYLING_APP.TERMUX_STYLING_ACTIVITY_NAME);
        try {
            startActivity(stylingIntent);
        } catch (ActivityNotFoundException | IllegalArgumentException e) {
            // The startActivity() call is not documented to throw IllegalArgumentException.
            // However, crash reporting shows that it sometimes does, so catch it here.
            new AlertDialog.Builder(this).setMessage(getString(R.string.error_styling_not_installed))
                .setPositiveButton(R.string.action_styling_install,
                    (dialog, which) -> ActivityUtils.startActivity(this, new Intent(Intent.ACTION_VIEW, Uri.parse(TermuxConstants.TERMUX_STYLING_FDROID_PACKAGE_URL))))
                .setNegativeButton(android.R.string.cancel, null).show();
        }
    }
    public boolean isKeepScreenOnRequested() {
        return (getWindow().getAttributes().flags & WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0;
    }

    public void toggleKeepScreenOn() {
        mPreferences.setKeepScreenOn(!mPreferences.shouldKeepScreenOn());
        updateKeepScreenOn();
    }

    private void updateKeepScreenOn() {
        boolean casting = mExternalDisplayController != null && mExternalDisplayController.isPresenting();
        boolean manual = mPreferences != null && mPreferences.shouldKeepScreenOn();
        boolean keepScreenOn = mScreenPowerForeground && mPreferences != null && (manual
            || (casting && mPreferences.shouldKeepScreenOnWhileCasting()));
        mTerminalStatusBar.setKeepScreenOn(keepScreenOn, !manual);
        if (mTermuxTerminalExtraKeys != null) mTermuxTerminalExtraKeys.updateKeepScreenButton(keepScreenOn);
        if (keepScreenOn) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    public void enterBlankScreen() {
        if (!mScreenPowerForeground || mShowingHome || mAppLock.isLocked()) return;
        if (mBlankScreen == null) mBlankScreen = new BlankScreen(getWindow());
        mTerminalView.stopTextSelectionMode();
        mBlankScreen.enter();
    }

    public boolean isScreenBlank() {
        return mBlankScreen != null && mBlankScreen.isActive();
    }

    public boolean exitBlankScreen() {
        return mBlankScreen != null && mBlankScreen.exit();
    }

    /**
     * For processes to access primary external storage (/sdcard, /storage/emulated/0, ~/storage/shared),
     * termux needs to be granted legacy WRITE_EXTERNAL_STORAGE or MANAGE_EXTERNAL_STORAGE permissions
     * if targeting targetSdkVersion 30 (android 11) and running on sdk 30 (android 11) and higher.
     */
    public void requestStoragePermission(boolean isPermissionCallback) {
        new Thread() {
            @Override
            public void run() {
                // Do not ask for permission again
                int requestCode = isPermissionCallback ? -1 : PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION;

                // If permission is granted, then also setup storage symlinks.
                if(PermissionUtils.checkAndRequestLegacyOrManageExternalStoragePermission(
                    TermuxActivity.this, requestCode, !isPermissionCallback)) {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_granted_on_request));

                    TermuxInstaller.setupStorageSymlinks(TermuxActivity.this);
                } else {
                    if (isPermissionCallback)
                        Logger.logInfoAndShowToast(TermuxActivity.this, LOG_TAG,
                            getString(com.termux.shared.R.string.msg_storage_permission_not_granted_on_request));
                }
            }
        }.start();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, @Nullable Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == TerminalAttachments.REQUEST_PICK) {
            attachments.result(resultCode, data);
            return;
        }
        if (requestCode == REQUEST_SSH_HOSTS && resultCode == RESULT_OK && data != null) {
            if (mTermuxService == null) {
                mPendingSshAction = data;
            } else {
                launchSshAction(data);
            }
            return;
        }
        Logger.logVerbose(LOG_TAG, "onActivityResult: requestCode: " + requestCode + ", resultCode: "  + resultCode + ", data: "  + IntentUtils.getIntentString(data));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        Logger.logVerbose(LOG_TAG, "onRequestPermissionsResult: requestCode: " + requestCode + ", permissions: "  + Arrays.toString(permissions) + ", grantResults: "  + Arrays.toString(grantResults));
        if (requestCode == PermissionUtils.REQUEST_GRANT_STORAGE_PERMISSION) {
            requestStoragePermission(true);
        }
    }



    public int getNavBarHeight() {
        return mNavBarHeight;
    }

    public TermuxActivityRootView getTermuxActivityRootView() {
        return mTermuxActivityRootView;
    }

    public View getTermuxActivityBottomSpaceView() {
        return mTermuxActivityBottomSpaceView;
    }

    public ExtraKeysView getExtraKeysView() {
        return mExtraKeysView;
    }

    public TermuxTerminalExtraKeys getTermuxTerminalExtraKeys() {
        return mTermuxTerminalExtraKeys;
    }

    public void setExtraKeysView(ExtraKeysView extraKeysView) {
        mExtraKeysView = extraKeysView;
    }



    public ViewPager getTerminalToolbarViewPager() {
        return (ViewPager) findViewById(R.id.terminal_toolbar_view_pager);
    }

    public float getTerminalToolbarDefaultHeight() {
        return mTerminalToolbarDefaultHeight;
    }

    public boolean isTerminalViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 0;
    }

    public boolean isTerminalToolbarTextInputViewSelected() {
        return getTerminalToolbarViewPager().getCurrentItem() == 1;
    }



    @Override public List<String> getSessionTitles() {
        List<String> titles = new ArrayList<>();
        if (mTermuxService != null) {
            List<TermuxSession> sessions = mTermuxService.getTermuxSessions();
            for (int i = 0; i < sessions.size(); i++) titles.add(TermuxHomeView.sessionName(this, sessions.get(i).getTerminalSession(), i + 1));
        }
        return titles;
    }

    @Override public int getCurrentSessionIndex() {
        return mTermuxService == null ? -1 : mTermuxService.getIndexOfSession(getCurrentSession());
    }

    @Override public void selectSession(int index) {
        if (mTermuxService == null) return;
        List<TermuxSession> sessions = mTermuxService.getTermuxSessions();
        if (index >= 0 && index < sessions.size()) mTermuxTerminalSessionActivityClient.setCurrentSession(sessions.get(index).getTerminalSession());
    }

    @Override public Object getSessionHandle(int index) {
        if (mTermuxService == null) return null;
        List<TermuxSession> sessions = mTermuxService.getTermuxSessions();
        return index >= 0 && index < sessions.size() ? sessions.get(index).getTerminalSession() : null;
    }

    @Override public void selectSessionHandle(Object handle) {
        if (mTermuxService == null || !(handle instanceof TerminalSession)) return;
        if (mTermuxService.getIndexOfSession((TerminalSession) handle) < 0) return;
        mTermuxTerminalSessionActivityClient.setCurrentSession((TerminalSession) handle);
    }

    @Override public List<SshHost> getSshHosts() { return SshHostStore.load(this); }

    @Override public void askText(int title, String initial, java.util.function.Consumer<String> ok) {
        EditText input = new EditText(this);
        input.setSingleLine(true); input.setText(initial); input.setSelection(input.length());
        AlertDialog dialog = new AlertDialog.Builder(this, R.style.TermuxTerminalLinkDialog)
            .setTitle(title).setView(input).setPositiveButton(android.R.string.ok, null)
            .setNegativeButton(android.R.string.cancel, null).create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (!com.termux.app.files.FileCommands.validName(value)) { input.setError(getString(R.string.files_invalid_name)); return; }
            dialog.dismiss(); ok.accept(value);
        });
    }
    @Override public void openDownload(SshHost host, List<String> paths) {
        startActivity(com.termux.app.files.FileBrowserActivity.downloadIntent(this, host, paths));
    }
    @Override public boolean runUpload(SshHost host, List<String> paths, String dir) {
        return SshLauncher.runTransfer(this, com.termux.app.ssh.RemoteFileBackend.uploadScript(host, paths, dir)
            + "printf '%s\\n' " + SshCommandBuilder.shellQuote(getString(R.string.desktop_file_transfer_close))
            + "; read -r _\n", null, java.util.UUID.randomUUID().toString(),
            getString(R.string.terminal_status_to_host, host.displayName(), dir), true);
    }
    @Override public void toast(String msg) { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show(); }

    @Override public void onDesktopItemPlaceholder(String what) {
        Toast.makeText(this, getString(R.string.desktop_coming_soon, what), Toast.LENGTH_SHORT).show();
    }

    public void termuxSessionListNotifyUpdated() {
        if (mExternalDisplayController != null) mExternalDisplayController.onSessionsChanged();
        updateSessionTabs();
        refreshQuickSessions();
        if (mShowingHome && mIsVisible) renderHome();
    }

    public boolean isVisible() {
        return mIsVisible;
    }

    public boolean isOnResumeAfterOnCreate() {
        return mIsOnResumeAfterOnCreate;
    }

    public boolean isActivityRecreated() {
        return mIsActivityRecreated;
    }



    public TermuxService getTermuxService() {
        return mTermuxService;
    }

    public TerminalView getTerminalView() {
        return mTerminalView;
    }

    public TermuxTerminalViewClient getTermuxTerminalViewClient() {
        return mTermuxTerminalViewClient;
    }

    public TermuxTerminalSessionActivityClient getTermuxTerminalSessionClient() {
        return mTermuxTerminalSessionActivityClient;
    }

    @Nullable
    public TerminalSession getCurrentSession() {
        if (mTerminalView != null)
            return mTerminalView.getCurrentSession();
        else
            return null;
    }

    public TermuxAppSharedPreferences getPreferences() {
        return mPreferences;
    }

    public TermuxAppSharedProperties getProperties() {
        return mProperties;
    }




    public static void updateTermuxActivityStyling(Context context, boolean recreateActivity) {
        // Make sure that terminal styling is always applied.
        Intent stylingIntent = new Intent(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        stylingIntent.putExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, recreateActivity);
        context.sendBroadcast(stylingIntent);
    }

    private void registerTermuxActivityBroadcastReceiver() {
        IntentFilter intentFilter = new IntentFilter();
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_RELOAD_STYLE);
        intentFilter.addAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);

        registerReceiver(mTermuxActivityBroadcastReceiver, intentFilter);
    }

    private void unregisterTermuxActivityBroadcastReceiver() {
        unregisterReceiver(mTermuxActivityBroadcastReceiver);
    }

    private void fixTermuxActivityBroadcastReceiverIntent(Intent intent) {
        if (intent == null) return;

        String extraReloadStyle = intent.getStringExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
        if ("storage".equals(extraReloadStyle)) {
            intent.removeExtra(TERMUX_ACTIVITY.EXTRA_RELOAD_STYLE);
            intent.setAction(TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS);
        }
    }

    class TermuxActivityBroadcastReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;

            if (mIsVisible) {
                fixTermuxActivityBroadcastReceiverIntent(intent);

                switch (intent.getAction()) {
                    case TERMUX_ACTIVITY.ACTION_NOTIFY_APP_CRASH:
                        Logger.logDebug(LOG_TAG, "Received intent to notify app crash");
                        TermuxCrashUtils.notifyAppCrashFromCrashLogFile(context, LOG_TAG);
                        return;
                    case TERMUX_ACTIVITY.ACTION_RELOAD_STYLE:
                        Logger.logDebug(LOG_TAG, "Received intent to reload styling");
                        reloadActivityStyling(intent.getBooleanExtra(TERMUX_ACTIVITY.EXTRA_RECREATE_ACTIVITY, true));
                        return;
                    case TERMUX_ACTIVITY.ACTION_REQUEST_PERMISSIONS:
                        Logger.logDebug(LOG_TAG, "Received intent to request storage permissions");
                        requestStoragePermission(false);
                        return;
                    default:
                }
            }
        }
    }

    /** Reload extra keys and styling, e.g. after the extra keys layout was changed in-app. */
    public void reloadExtraKeys() {
        CrashReporter.action("Reload shortcut bar");
        long started = android.os.SystemClock.elapsedRealtime();
        reloadActivityStyling(false);
        CrashReporter.logSlowMainThreadWork("Reload shortcut bar", started);
    }

    private void reloadActivityStyling(boolean recreateActivity) {
        if (mProperties != null) {
            reloadProperties();

            if (mTermuxTerminalExtraKeys != null)
                mTermuxTerminalExtraKeys.setExtraKeys();

            if (mExtraKeysView != null) {
                mExtraKeysView.setButtonTextAllCaps(mProperties.shouldExtraKeysTextBeAllCaps());
                mExtraKeysView.reload(mTermuxTerminalExtraKeys.getExtraKeysInfo(), mTerminalToolbarDefaultHeight);
            }

            // Update NightMode.APP_NIGHT_MODE
            TermuxThemeUtils.setAppNightMode(mProperties.getNightMode());
        }

        setMargins();
        setTerminalToolbarHeight();

        FileReceiverActivity.updateFileReceiverActivityComponentsState(this);

        if (mTermuxTerminalSessionActivityClient != null)
            mTermuxTerminalSessionActivityClient.onReloadActivityStyling();

        if (mTermuxTerminalViewClient != null)
            mTermuxTerminalViewClient.onReloadActivityStyling();

        // Changing the theme requires recreating the activity.
        // It will destroy the activity, including all stored variables and views, and onCreate()
        // will be called again. Extra keys input text, terminal sessions and transcripts will be preserved.
        if (recreateActivity) {
            Logger.logDebug(LOG_TAG, "Recreating activity");
            TermuxActivity.this.recreate();
        }
    }



    public static void startTermuxActivity(@NonNull final Context context) {
        ActivityUtils.startActivity(context, newInstance(context));
    }

    public static Intent newInstance(@NonNull final Context context) {
        Intent intent = new Intent(context, TermuxActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return intent;
    }


    private static void applyCutoutPadding(View view) {
        if (view == null) return;
        ViewCompat.setOnApplyWindowInsetsListener(view, (v, insets) -> {
            androidx.core.graphics.Insets cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout());
            v.setPadding(cutout.left, v.getPaddingTop(), cutout.right, v.getPaddingBottom());
            return insets;
        });
    }

}
