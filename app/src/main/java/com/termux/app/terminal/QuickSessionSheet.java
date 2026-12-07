package com.termux.app.terminal;

import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.crash.CrashReporter;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.home.TermuxHomeView;
import com.termux.app.ssh.RemoteMuxClient;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.terminal.io.TermuxConfigMenu;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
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
    private final Runnable poll = () -> loadRemote(null);
    private final Map<String, Map<String, Long>> seenByHost = new HashMap<>();

    private Dialog dialog;
    private TextView castAction;
    private LinearLayout localRows;
    private LinearLayout remoteRows;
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
        host = SshLauncher.sessionHost(activity, service.getTermuxSessionForTerminalSession(activity.getCurrentSession()));
        remote = Collections.emptyList();
        remoteStatus = R.string.quick_sessions_loading;
        changingRemote = false;

        Dialog sheet = new Dialog(theme);
        sheet.setOwnerActivity(activity);
        dialog = sheet;
        sheet.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout surface = column();
        surface.setBackgroundColor(color(R.color.extra_keys_surface));
        surface.setPadding(dp(16), dp(8), dp(16), dp(12));

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = label(activity.getString(R.string.action_config_menu_sessions), 20, R.color.terminal_home_text);
        ViewCompat.setAccessibilityHeading(title, true);
        header.addView(title, new LinearLayout.LayoutParams(0, dp(48), 1));
        TextView settings = action(R.string.action_terminal_menu);
        settings.setOnClickListener(v -> TermuxConfigMenu.show(activity, v, sheet::dismiss));
        header.addView(settings);
        surface.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setFillViewport(true);
        LinearLayout lists = column();
        scroll.addView(lists);
        surface.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        addTerminalActions(sheet, lists);
        lists.addView(localRows = column());
        lists.addView(remoteRows = column());

        sheet.setContentView(surface);
        Window window = sheet.getWindow();
        window.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        window.setGravity(Gravity.BOTTOM);
        window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        window.setDimAmount(0.45f);
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
        sheet.setOnDismissListener(d -> {
            main.removeCallbacks(poll);
            cancelRemoteProbe();
            if (dialog == sheet) {
                dialog = null;
                castAction = null;
                localRows = null;
                remoteRows = null;
                host = null;
                remote = Collections.emptyList();
            }
        });
        sheet.show();
        window.setLayout(-1, Math.min(dp(480), activity.getWindow().getDecorView().getHeight() * 2 / 3));
        refresh();
        if (host != null) loadRemote(null);
    }

    private void addTerminalActions(Dialog sheet, LinearLayout list) {
        TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
        TextView newSession = addAction(sheet, list, R.string.action_new_session,
            () -> sessions.addNewSession(false, null));
        newSession.setOnLongClickListener(v -> {
            sheet.dismiss();
            TextInputDialogUtils.textInput(activity, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, name -> sessions.addNewSession(false, name),
                R.string.action_new_session_failsafe, name -> sessions.addNewSession(true, name),
                -1, null, null);
            return true;
        });
        if (activity.hasRemoteMuxTabs()) {
            addAction(sheet, list, R.string.amux_tabs, activity::showRemoteMuxTabs);
        }
        addAction(sheet, list, R.string.action_config_menu_settings, activity::openSettings);
        addAction(sheet, list, R.string.remote_android_title, () -> activity.startActivity(
            new android.content.Intent(activity, com.termux.app.remote.RemoteAndroidActivity.class)));
        TextView keyboard = addAction(sheet, list, R.string.action_toggle_soft_keyboard,
            activity::toggleTerminalKeyboard);
        keyboard.setOnLongClickListener(v -> {
            sheet.dismiss();
            activity.toggleTerminalToolbar();
            return true;
        });
        addAction(sheet, list, activity.getPreferences().shouldKeepScreenOn()
            ? R.string.action_turn_off_keep_screen_on : R.string.action_toggle_keep_screen_on,
            activity::toggleKeepScreenOn);
        if (!activity.isShowingHome()) {
            addAction(sheet, list, R.string.action_blank_screen, activity::enterBlankScreen);
        }
        castAction = addAction(sheet, list, activity.getExternalDisplayAction(), activity::toggleExternalDisplay);
    }

    private TextView addAction(Dialog sheet, LinearLayout list, int title, Runnable callback) {
        TextView item = action(title);
        item.setGravity(Gravity.CENTER_VERTICAL);
        item.setOnClickListener(v -> {
            sheet.dismiss();
            callback.run();
        });
        list.addView(item);
        return item;
    }

    public void refreshExternalDisplayAction() {
        if (castAction != null) castAction.setText(activity.getExternalDisplayAction());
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
        heading(localRows, activity.getString(R.string.quick_sessions_device));
        int position = 0;
        for (TermuxSession item : service.getTermuxSessions()) {
            TerminalSession session = item.getTerminalSession();
            int index = position++;
            String name = TermuxHomeView.sessionName(activity, session, position);
            row(localRows, name, session == activity.getCurrentSession(), service.hasSessionActivity(session),
                () -> {
                    dismiss();
                    activity.openSession(session);
                },
                v -> {
                    dismiss();
                    activity.showSessionActions(session, index);
                });
        }
        renderRemote();
    }

    private void renderRemote() {
        remoteRows.removeAllViews();
        if (host == null) return;
        heading(remoteRows, host.displayName());
        if (remote.isEmpty() || remoteStatus == R.string.quick_sessions_remote_error) {
            remoteRows.addView(label(activity.getString(remoteStatus), 14, R.color.terminal_home_secondary));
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
            String name = activity.getString(R.string.quick_sessions_remote_name, session.name, session.mux);
            row(remoteRows, name, current, unread, () -> selectRemote(session),
                session.canModify() ? v -> showRemoteActions(v, session) : null);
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

    private void row(LinearLayout list, String name, boolean current, boolean unread, Runnable select,
                     View.OnClickListener actions) {
        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        TextView target = label(name, 16, current || unread ? R.color.extra_keys_accent : R.color.terminal_home_text);
        if (unread) target.setText(activity.getString(R.string.quick_sessions_activity, name));
        target.setSingleLine(true);
        target.setEllipsize(TextUtils.TruncateAt.END);
        ViewCompat.setStateDescription(target, current ? activity.getString(R.string.quick_sessions_current) : null);
        target.setSelected(current);
        target.setOnClickListener(v -> select.run());
        clickable(target);
        line.addView(target, new LinearLayout.LayoutParams(0, dp(48), 1));

        if (actions != null) {
            target.setOnLongClickListener(v -> {
                actions.onClick(v);
                return true;
            });
            TextView more = action(R.string.quick_sessions_more);
            more.setContentDescription(activity.getString(R.string.quick_sessions_more_for, name));
            more.setOnClickListener(actions);
            line.addView(more, new LinearLayout.LayoutParams(dp(48), dp(48)));
        }
        list.addView(line);
    }

    private void heading(LinearLayout list, String title) {
        TextView heading = label(title, 14, R.color.terminal_home_secondary);
        heading.setPadding(0, dp(12), 0, dp(4));
        ViewCompat.setAccessibilityHeading(heading, true);
        list.addView(heading);
    }

    private TextView action(int title) {
        TextView view = label(activity.getString(title), 14, R.color.extra_keys_accent);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(48));
        view.setPadding(dp(8), 0, dp(8), 0);
        clickable(view);
        return view;
    }

    private void clickable(TextView text) {
        TypedValue background = new TypedValue();
        if (theme.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true)) {
            text.setBackgroundResource(background.resourceId);
        }
        text.setFocusable(true);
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
