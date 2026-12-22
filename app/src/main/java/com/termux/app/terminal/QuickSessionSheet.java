package com.termux.app.terminal;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.core.widget.NestedScrollView;

import com.google.android.material.bottomsheet.BottomSheetBehavior;
import com.google.android.material.bottomsheet.BottomSheetDialog;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.home.TermuxHomeView;
import com.termux.app.ssh.RemoteMuxClient;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.terminal.io.TermuxConfigMenu;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.view.KeyboardUtils;
import com.termux.terminal.TerminalSession;

import java.io.IOException;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/** Quick access to device terminals and multiplexers on the selected saved SSH host. */
public final class QuickSessionSheet {
    private final TermuxActivity activity;
    private final Context theme;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Remote list poll; paused while the activity is stopped (screen off/background) to save SSH round trips. */
    private final Runnable poll = this::pollRemote;
    private boolean pollPaused;
    private final Map<String, Map<String, Long>> seenByHost = new HashMap<>();

    private Dialog dialog;
    private TextView castAction;
    private LinearLayout localRows;
    private LinearLayout remoteRows;
    private TextView muxAction;
    private List<SshHost> savedHosts = Collections.emptyList();
    private SshHost host;
    private List<RemoteMuxSession> remote = Collections.emptyList();
    private int remoteStatus;
    private boolean changingRemote;
    private int requestId;
    private Future<?> remoteProbe;

    public QuickSessionSheet(TermuxActivity activity) {
        this.activity = activity;
        theme = new ContextThemeWrapper(activity, R.style.Theme_TermuxApp_ExtraKeys);
    }

    public void show() {
        TermuxService service = activity.getTermuxService();
        if (dialog != null || service == null || activity.isShowingHome()
            || activity.getAppLock().isLocked() || activity.isFinishing() || activity.isDestroyed()) return;
        TermuxSession initialSession = service.getTermuxSessionForTerminalSession(activity.getCurrentSession());
        remote = Collections.emptyList();
        remoteStatus = R.string.quick_sessions_loading;
        changingRemote = false;

        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(activity.getTerminalView());
        boolean keyboardActive = activity.getProperties().shouldEnableDisableSoftKeyboardOnToggle()
            ? !KeyboardUtils.areDisableSoftKeyboardFlagsSet(activity)
            : insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
        BottomSheetDialog sheet = new BottomSheetDialog(activity, R.style.Theme_TermuxApp_TerminalSheet);
        sheet.setOwnerActivity(activity);
        sheet.setTitle(R.string.action_terminal_menu);
        dialog = sheet;

        LinearLayout surface = column();
        ViewCompat.setAccessibilityPaneTitle(surface, activity.getText(R.string.action_terminal_menu));
        View handle = new View(activity);
        handle.setBackgroundResource(R.drawable.terminal_ui_handle);
        handle.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams handleParams = new LinearLayout.LayoutParams(dp(32), dp(4));
        handleParams.gravity = Gravity.CENTER_HORIZONTAL;
        handleParams.topMargin = size(R.dimen.terminal_ui_gap);
        handleParams.bottomMargin = size(R.dimen.terminal_ui_gap);
        surface.addView(handle, handleParams);

        NestedScrollView scroll = new NestedScrollView(activity);
        scroll.setClipToPadding(false);
        int padding = size(R.dimen.terminal_ui_padding);
        scroll.setPadding(padding, 0, padding, padding);
        LinearLayout content = column();
        scroll.addView(content);
        surface.addView(scroll, new LinearLayout.LayoutParams(-1, -2));
        addQuickActions(sheet, content, keyboardActive);
        content.addView(localRows = column());
        content.addView(remoteRows = column());
        addSecondaryActions(sheet, content);

        sheet.setContentView(surface);
        sheet.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        BottomSheetBehavior<?> behavior = sheet.getBehavior();
        behavior.setMaxHeight(Math.round(activity.getWindow().getDecorView().getHeight() * 0.88f));
        behavior.setSkipCollapsed(true);
        behavior.setState(BottomSheetBehavior.STATE_EXPANDED);
        sheet.setOnDismissListener(d -> {
            main.removeCallbacks(poll);
            pollPaused = false;
            cancelRemoteProbe();
            if (dialog == sheet) {
                dialog = null;
                castAction = null;
                localRows = null;
                remoteRows = null;
                muxAction = null;
                savedHosts = Collections.emptyList();
                host = null;
                remote = Collections.emptyList();
            }
        });
        sheet.show();
        refresh();
        loadSavedHosts(sheet, initialSession);
    }

    private void loadSavedHosts(Dialog sheet, TermuxSession initialSession) {
        Context context = activity.getApplicationContext();
        remoteProbe = worker.submit(() -> {
            List<SshHost> hosts = SshHostStore.load(context);
            SshHost initialHost = SshLauncher.findSessionHost(initialSession, hosts);
            main.post(() -> {
                if (dialog != sheet || !sheet.isShowing() || worker.isShutdown()) return;
                remoteProbe = null;
                savedHosts = hosts;
                host = initialHost;
                refresh();
                if (host != null) loadRemote(null);
            });
        });
    }

    private void addQuickActions(Dialog sheet, LinearLayout content, boolean keyboardActive) {
        TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
        LinearLayout firstRow = new LinearLayout(activity);
        LinearLayout secondRow = firstRow;
        content.addView(firstRow);
        TextView newSession = quickAction(sheet, firstRow, R.string.action_new_session, R.drawable.ic_add,
            true, false, null, () -> sessions.addNewSession(false, null));
        newSession.setOnLongClickListener(v -> {
            sheet.dismiss();
            TextInputDialogUtils.textInput(activity, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, name -> sessions.addNewSession(false, name),
                R.string.action_new_session_failsafe, name -> sessions.addNewSession(true, name),
                -1, null, null);
            return true;
        });
        TextView keyboard = quickAction(sheet, firstRow, R.string.action_toggle_soft_keyboard,
            R.drawable.ic_terminal_keyboard, false, keyboardActive, null, activity::toggleTerminalKeyboard);
        keyboard.setOnLongClickListener(v -> {
            sheet.dismiss();
            activity.toggleTerminalToolbar();
            return true;
        });
        castAction = quickAction(sheet, firstRow, R.string.terminal_menu_cast,
            R.drawable.ic_cast, false, false, null, activity::toggleExternalDisplay);
        refreshExternalDisplayAction();

        boolean keepScreenOn = activity.getPreferences().shouldKeepScreenOn();
        // TMX-79: only when the KEEPSCREEN key is not on the toolbar, so the action is never duplicated.
        if (activity.getTermuxTerminalExtraKeys() == null || !activity.getTermuxTerminalExtraKeys()
            .hasKey(com.termux.app.extrakeys.ExtraKeysLayout.KEEP_SCREEN_KEY)) quickAction(sheet, secondRow, R.string.action_toggle_keep_screen_on, R.drawable.ic_keep_screen_on,
            false, keepScreenOn, activity.getText(keepScreenOn ? R.string.action_turn_off_keep_screen_on
                : R.string.action_toggle_keep_screen_on),
            activity::toggleKeepScreenOn);
        quickAction(sheet, secondRow, R.string.terminal_menu_black_screen, R.drawable.ic_blank_screen,
            false, activity.isScreenBlank(), null, activity::enterBlankScreen);
    }

    private TextView quickAction(Dialog sheet, LinearLayout row, int title, int icon, boolean primary,
                                 boolean selected, CharSequence description, Runnable callback) {
        TextView item = action(title);
        item.setGravity(Gravity.CENTER);
        item.setTextSize(11);
        item.setMaxLines(2);
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setMinHeight(dp(72));
        item.setPadding(dp(2), dp(8), dp(2), dp(6));
        item.setCompoundDrawablePadding(dp(2));
        item.setTag(icon);
        setActionState(item, primary, selected, description);
        item.setOnClickListener(v -> {
            sheet.dismiss();
            callback.run();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -1, 1);
        params.bottomMargin = dp(4);
        if (row.getChildCount() > 0) params.setMarginStart(dp(4));
        row.addView(item, params);
        return item;
    }

    /** Primary = action button; toggles show on/off through an outlined, accent-tinted "on" state. */
    private void setActionState(TextView item, boolean primary, boolean selected, CharSequence description) {
        item.setBackgroundResource(primary ? R.drawable.terminal_ui_primary
            : selected ? R.drawable.terminal_ui_toggle_on : R.drawable.terminal_ui_pill);
        int tint = primary ? R.color.terminal_ui_on_accent
            : selected ? R.color.terminal_ui_accent : R.color.terminal_ui_text;
        if (item.getTag() instanceof Integer)
            item.setCompoundDrawablesRelativeWithIntrinsicBounds(null, icon((Integer) item.getTag(), tint), null, null);
        item.setTextColor(color(tint));
        item.setSelected(selected);
        item.setContentDescription(description);
        if (!primary) ViewCompat.setStateDescription(item, activity.getString(
            selected ? R.string.state_toggle_on : R.string.state_toggle_off));
    }

    private void addSecondaryActions(Dialog sheet, LinearLayout content) {
        secondaryRow = null;
        heading(content, activity.getString(R.string.terminal_menu_more_actions));
        TermuxConfigMenu.forEachSecondaryAction(activity, (id, order, title, callback) ->
            addSecondaryAction(sheet, content, title, callback));
        muxAction = addSecondaryAction(sheet, content, R.string.amux_tabs, activity::showRemoteMuxTabs);
    }

    private LinearLayout secondaryRow;

    private TextView addSecondaryAction(Dialog sheet, LinearLayout content, int title, Runnable callback) {
        TextView item = action(title);
        item.setTextSize(13);
        item.setGravity(Gravity.CENTER);
        item.setMaxLines(2);
        item.setEllipsize(TextUtils.TruncateAt.END);
        item.setMinHeight(dp(36));
        item.setPadding(dp(6), dp(4), dp(6), dp(4));
        item.setBackgroundResource(R.drawable.terminal_ui_pill);
        item.setOnClickListener(v -> {
            sheet.dismiss();
            callback.run();
        });
        if (secondaryRow == null || secondaryRow.getParent() != content || secondaryRow.getChildCount() >= 3) {
            secondaryRow = new LinearLayout(activity);
            LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
            rowParams.bottomMargin = dp(4);
            content.addView(secondaryRow, rowParams);
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1);
        if (secondaryRow.getChildCount() > 0) params.setMarginStart(dp(4));
        secondaryRow.addView(item, params);
        return item;
    }

    public void refreshExternalDisplayAction() {
        if (castAction == null) return;
        int action = activity.getExternalDisplayAction();
        setActionState(castAction, false, action == R.string.action_stop_external_display, activity.getText(action));
    }

    private void pollRemote() {
        if (activity.isVisible()) loadRemote(null);
        else pollPaused = true;
    }

    /** Resume the remote poll paused by {@link #poll} once the activity is visible again. */
    public void onActivityVisible() {
        if (!pollPaused) return;
        pollPaused = false;
        loadRemote(null);
    }

    public void dismiss() {
        if (dialog != null) dialog.dismiss();
    }

    public void destroy() {
        dismiss();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    public void refresh() {
        TermuxService service = activity.getTermuxService();
        if (dialog == null || service == null) return;
        localRows.removeAllViews();
        muxAction.setVisibility(activity.hasRemoteMuxTabs() ? View.VISIBLE : View.GONE);
        collapsibleHeading(localRows, activity.getString(R.string.action_config_menu_sessions)
            + " (" + service.getTermuxSessions().size() + ")", sLocalCollapsed, () -> sLocalCollapsed = !sLocalCollapsed);
        if (sLocalCollapsed) {
            renderRemote();
            return;
        }
        if (service.getTermuxSessions().isEmpty()) {
            localRows.addView(label(activity.getString(R.string.terminal_menu_no_sessions), 14,
                R.color.terminal_ui_secondary));
        }
        int position = 0;
        for (TermuxSession item : service.getTermuxSessions()) {
            TerminalSession session = item.getTerminalSession();
            int index = position++;
            String name = TermuxHomeView.sessionName(activity, session, position);
            SshHost sessionHost = SshLauncher.findSessionHost(item, savedHosts);
            String hostName = sessionHost != null ? sessionHost.displayName() : activity.getString(
                SshLauncher.isManagedSshSession(item) ? R.string.terminal_menu_session_remote : R.string.quick_sessions_device);
            int status = session.isRunning() ? R.string.status_home_running : R.string.terminal_menu_session_ended;
            row(localRows, name, hostName, status, session == activity.getCurrentSession(), service.hasSessionActivity(session),
                () -> {
                    dismiss();
                    activity.openSession(session);
                },
                v -> {
                    dismiss();
                    activity.showSessionActions(session, index);
                },
                () -> {
                    TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
                    if (session.isRunning()) {
                        sessions.confirmCloseSession(session, name);
                    } else {
                        sessions.removeFinishedSession(session);
                        main.post(this::refresh);
                    }
                });
        }
        renderRemote();
    }

    private void renderRemote() {
        remoteRows.removeAllViews();
        if (host == null) return;
        collapsibleHeading(remoteRows, host.displayName() + (remote.isEmpty() ? "" : " (" + remote.size() + ")"),
            sRemoteCollapsed, () -> sRemoteCollapsed = !sRemoteCollapsed);
        if (sRemoteCollapsed) return;
        if (remote.isEmpty() || remoteStatus == R.string.quick_sessions_remote_error) {
            remoteRows.addView(label(activity.getString(remoteStatus), 14, R.color.terminal_ui_secondary));
            return;
        }
        Map<String, Long> seen = seenByHost.get(SshLauncher.hostKey(host));
        for (RemoteMuxSession session : remote) {
            TerminalSession live = findAttached(session);
            boolean current = live != null && live == activity.getCurrentSession();
            Long lastSeen = seen.get(session.key());
            if (current) seen.put(session.key(), session.activity);
            boolean unread = !current && lastSeen != null && session.activity > lastSeen;
            TermuxService service = activity.getTermuxService();
            if (!current && live != null && service != null) unread |= service.hasSessionActivity(live);
            String hostName = activity.getString(R.string.quick_sessions_remote_name, host.displayName(), session.mux);
            row(remoteRows, session.name, hostName, R.string.status_home_running, current, unread, () -> selectRemote(session),
                session.canModify() ? v -> showRemoteActions(v, session) : null, null);
        }
    }

    private TerminalSession findAttached(RemoteMuxSession remoteSession) {
        TermuxService service = activity.getTermuxService();
        if (service == null) return null;
        for (TermuxSession item : service.getTermuxSessions()) {
            if (item.getTerminalSession().isRunning() && SshLauncher.matchesRemoteSession(item, host, remoteSession)) {
                return item.getTerminalSession();
            }
        }
        // The original SSH terminal can fall back to a shell or switch mux targets interactively.
        return null;
    }

    private void selectRemote(RemoteMuxSession session) {
        if (changingRemote || host == null || dialog == null || !dialog.isShowing()) return;
        TerminalSession attached = findAttached(session);
        SshHost target = host;
        Map<String, Long> seen = seenByHost.get(SshLauncher.hostKey(target));
        if (seen == null || !seen.containsKey(session.key())) return;
        seen.put(session.key(), session.activity);
        dismiss();
        if (attached != null) {
            activity.openSession(attached);
        } else {
            activity.runSshSession(session.name + " · " + target.displayName(), RemoteMuxClient.attachScript(target, session));
        }
    }

    private void showRemoteActions(View anchor, RemoteMuxSession session) {
        if (changingRemote || dialog == null || !dialog.isShowing()) return;
        Dialog owner = dialog;
        PopupMenu menu = new PopupMenu(theme, anchor);
        menu.getMenu().add(0, 1, 0, R.string.action_session_rename);
        menu.getMenu().add(0, 2, 1, R.string.action_session_close);
        menu.setOnMenuItemClickListener(item -> {
            if (dialog != owner || !owner.isShowing()) return false;
            if (item.getItemId() == 1) {
                TextInputDialogUtils.textInput(activity, R.string.title_rename_session, session.name,
                    R.string.action_rename_session_confirm, name -> {
                        if (dialog != owner || !owner.isShowing()) return;
                        if (RemoteMuxSession.validName(name)) loadRemote(session.rename(name));
                        else activity.showToast(activity.getString(R.string.quick_sessions_invalid_name), true);
                    }, -1, null, -1, null, null);
            } else {
                new AlertDialog.Builder(theme)
                    .setMessage(activity.getString(R.string.title_session_close_confirm, session.name))
                    .setPositiveButton(R.string.action_session_close, (d, w) -> {
                        if (dialog == owner && owner.isShowing()) loadRemote(session.close());
                    })
                    .setNegativeButton(android.R.string.cancel, null)
                    .show();
            }
            return true;
        });
        menu.show();
    }

    private void loadRemote(String operation) {
        if (dialog == null || host == null || changingRemote || worker.isShutdown()) return;
        main.removeCallbacks(poll);
        Dialog owner = dialog;
        int request = ++requestId;
        SshHost target = host;
        Context context = activity.getApplicationContext();
        changingRemote = operation != null;
        if (changingRemote) CrashReporter.action("Change remote terminal session");
        cancelRemoteProbe();
        Runnable requestWork = () -> {
            boolean changeFailed = false;
            if (operation != null) {
                try {
                    RemoteMuxClient.change(context, target, operation);
                } catch (IOException | RuntimeException e) {
                    changeFailed = true;
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
            List<RemoteMuxSession> result = null;
            try {
                result = RemoteMuxClient.list(context, target);
            } catch (IOException | RuntimeException ignored) {
                // The host may be offline or may require interactive authentication.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            List<RemoteMuxSession> sessions = result;
            boolean failed = changeFailed;
            main.post(() -> {
                if (dialog != owner || request != requestId || worker.isShutdown()
                    || activity.isFinishing() || activity.isDestroyed()) return;
                changingRemote = false;
                if (failed) activity.showToast(activity.getString(R.string.quick_sessions_operation_error), true);
                int oldStatus = remoteStatus;
                boolean changed = sessions != null && !sameSnapshot(remote, sessions);
                if (sessions == null) {
                    remoteStatus = R.string.quick_sessions_remote_error;
                } else {
                    remote = sessions;
                    remoteStatus = R.string.quick_sessions_no_remote;
                    String key = SshLauncher.hostKey(target);
                    Map<String, Long> seen = seenByHost.get(key);
                    if (seen == null) {
                        seen = new HashMap<>();
                        seenByHost.put(key, seen);
                    }
                    Map<String, Long> next = new HashMap<>();
                    for (RemoteMuxSession session : sessions) {
                        Long previous = seen.get(session.key());
                        next.put(session.key(), previous == null ? session.activity : previous);
                    }
                    seenByHost.put(key, next);
                }
                if (oldStatus != remoteStatus || changed) renderRemote();
                main.removeCallbacks(poll);
                main.postDelayed(poll, 5000);
            });
        };
        if (operation == null) remoteProbe = worker.submit(requestWork);
        else worker.execute(requestWork);
    }

    private void cancelRemoteProbe() {
        if (remoteProbe != null) {
            remoteProbe.cancel(true);
            remoteProbe = null;
        }
    }

    private static boolean sameSnapshot(List<RemoteMuxSession> previous, List<RemoteMuxSession> now) {
        if (previous.size() != now.size()) return false;
        for (int i = 0; i < previous.size(); i++) {
            RemoteMuxSession old = previous.get(i);
            RemoteMuxSession current = now.get(i);
            if (!old.key().equals(current.key()) || !old.name.equals(current.name)
                || old.activity != current.activity) return false;
        }
        return true;
    }

    private void row(LinearLayout list, String name, String hostName, int status, boolean current,
                     boolean unread, Runnable select, View.OnClickListener actions, Runnable close) {
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackgroundResource(current ? R.drawable.terminal_ui_selected : R.drawable.terminal_ui_card);
        line.setPaddingRelative(dp(10), dp(2), dp(2), dp(2));

        ImageView sessionIcon = new ImageView(theme);
        sessionIcon.setImageDrawable(icon(R.drawable.ic_terminal_session,
            current ? R.color.terminal_ui_accent : R.color.terminal_ui_secondary));
        sessionIcon.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        line.addView(sessionIcon, new LinearLayout.LayoutParams(dp(18), dp(18)));

        LinearLayout details = column();
        details.setPaddingRelative(dp(10), 0, dp(4), 0);
        String suffix = status == R.string.status_home_running ? "" : " · " + activity.getString(status);
        TextView title = label((unread ? "● " : "") + name, 14, R.color.terminal_ui_text);
        title.setTypeface(null, current ? Typeface.BOLD : Typeface.NORMAL);
        title.setMaxLines(1);
        title.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(title);
        TextView hostLabel = label(hostName + suffix, 11, R.color.terminal_ui_secondary);
        hostLabel.setMaxLines(1);
        hostLabel.setEllipsize(TextUtils.TruncateAt.END);
        details.addView(hostLabel);
        line.addView(details, new LinearLayout.LayoutParams(0, -2, 1));

        line.setFocusable(true);
        line.setSelected(current);
        line.setOnClickListener(v -> select.run());
        line.setContentDescription(activity.getString(R.string.terminal_menu_session_description,
            name, hostName, activity.getString(status)));
        ViewCompat.setStateDescription(line, current ? activity.getString(R.string.quick_sessions_current)
            : unread ? activity.getString(R.string.terminal_menu_session_activity) : null);
        details.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        if (actions != null) {
            line.setOnLongClickListener(v -> {
                actions.onClick(v);
                return true;
            });
            if (close == null) {
                TextView more = action(R.string.quick_sessions_more);
                more.setGravity(Gravity.CENTER);
                more.setTextSize(18);
                more.setContentDescription(activity.getString(R.string.quick_sessions_more_for, name));
                more.setOnClickListener(actions);
                line.addView(more, new LinearLayout.LayoutParams(dp(40), dp(40)));
            }
        }
        if (close != null) {
            TextView closeButton = label("✕", 16, R.color.terminal_ui_secondary);
            closeButton.setGravity(Gravity.CENTER);
            closeButton.setFocusable(true);
            closeButton.setContentDescription(activity.getString(R.string.quick_sessions_close_for, name));
            closeButton.setOnClickListener(v -> close.run());
            line.addView(closeButton, new LinearLayout.LayoutParams(dp(40), dp(40)));
        }
        LinearLayout.LayoutParams lineParams = new LinearLayout.LayoutParams(-1, -2);
        lineParams.bottomMargin = dp(3);
        list.addView(line, lineParams);
    }

    private void addSpacedRow(LinearLayout list, View view) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = size(R.dimen.terminal_ui_gap);
        list.addView(view, params);
    }

    private static boolean sLocalCollapsed;
    private static boolean sRemoteCollapsed;

    private void collapsibleHeading(LinearLayout list, String title, boolean collapsed, Runnable toggle) {
        TextView heading = label((collapsed ? "▸ " : "▾ ") + title, 14, R.color.terminal_ui_text);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(4));
        heading.setFocusable(true);
        heading.setBackgroundResource(android.R.color.transparent);
        ViewCompat.setAccessibilityHeading(heading, true);
        heading.setOnClickListener(v -> {
            toggle.run();
            refresh();
        });
        list.addView(heading);
    }

    private void heading(LinearLayout list, String title) {
        TextView heading = label(title, 16, R.color.terminal_ui_text);
        heading.setTypeface(null, Typeface.BOLD);
        heading.setPadding(0, dp(8), 0, dp(4));
        ViewCompat.setAccessibilityHeading(heading, true);
        list.addView(heading);
    }

    private TextView action(int title) {
        TextView view = label(activity.getString(title), 14, R.color.terminal_ui_text);
        view.setMinHeight(size(R.dimen.terminal_ui_touch_target));
        view.setFocusable(true);
        return view;
    }

    private Drawable icon(int id, int tint) {
        Drawable drawable = DrawableCompat.wrap(ContextCompat.getDrawable(theme, id)).mutate();
        DrawableCompat.setTintList(drawable, ColorStateList.valueOf(color(tint)));
        return drawable;
    }

    private int size(int id) {
        return activity.getResources().getDimensionPixelSize(id);
    }

    private TextView label(String text, int size, int color) {
        TextView view = new TextView(theme);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color(color));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private int color(int id) {
        return ContextCompat.getColor(activity, id);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
