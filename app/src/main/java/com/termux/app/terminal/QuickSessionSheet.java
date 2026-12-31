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
import android.util.TypedValue;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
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
import com.termux.app.extrakeys.ExtraKeysLayout;
import com.termux.app.ssh.RemoteMuxClient;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.terminal.io.TermuxConfigMenu;
import com.termux.shared.termux.interact.TextInputDialogUtils;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.shared.view.KeyboardUtils;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * TMX-87: the terminal ⋮ sheet. One merged session list (open sessions, then server sessions of the
 * current host that are not open yet, then "+ new"), a row of small toggles, then a plain action list.
 */
public final class QuickSessionSheet {
    /** Remote list refresh while the sheet is open. */
    private static final long POLL_MS = 5000;

    private final TermuxActivity activity;
    private final Context theme;
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    /** Remote list poll; paused while the activity is stopped (screen off/background) to save SSH round trips. */
    private final Runnable poll = this::pollRemote;
    private boolean pollPaused;

    private Dialog dialog;
    private LinearLayout sessionRows;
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
        content.addView(sessionRows = column());
        divider(content);
        addToggles(sheet, content);
        divider(content);
        TermuxConfigMenu.forEachSecondaryAction(activity, (id, order, title, icon, callback) ->
            menuRow(sheet, content, title, icon, callback));
        if (activity.getSysInfo() != null && activity.getSysInfo().isHiddenForCurrent()) {
            menuRow(sheet, content, R.string.sysinfo_show_button, R.drawable.ic_terminal_session,
                () -> activity.getSysInfo().showForCurrent());
        }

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
                sessionRows = null;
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

    /** Small uniform icon toggles: keyboard, keep screen on (when not on the toolbar), black screen. */
    private void addToggles(Dialog sheet, LinearLayout content) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        content.addView(row, new LinearLayout.LayoutParams(-1, -2));
        WindowInsetsCompat insets = ViewCompat.getRootWindowInsets(activity.getTerminalView());
        boolean keyboardActive = activity.getProperties().shouldEnableDisableSoftKeyboardOnToggle()
            ? !KeyboardUtils.areDisableSoftKeyboardFlagsSet(activity)
            : insets != null && insets.isVisible(WindowInsetsCompat.Type.ime());
        View keyboard = toggle(sheet, row, R.string.action_toggle_soft_keyboard, R.drawable.ic_terminal_keyboard,
            keyboardActive, activity::toggleTerminalKeyboard);
        keyboard.setOnLongClickListener(v -> {
            sheet.dismiss();
            activity.toggleTerminalToolbar();
            return true;
        });
        // TMX-79: only when the KEEPSCREEN key is not on the toolbar, so the action is never duplicated.
        if (activity.getTermuxTerminalExtraKeys() == null
            || !activity.getTermuxTerminalExtraKeys().hasKey(ExtraKeysLayout.KEEP_SCREEN_KEY)) {
            toggle(sheet, row, R.string.action_toggle_keep_screen_on, R.drawable.ic_keep_screen_on,
                activity.getPreferences().shouldKeepScreenOn(), activity::toggleKeepScreenOn);
        }
        toggle(sheet, row, R.string.terminal_menu_black_screen, R.drawable.ic_blank_screen,
            activity.isScreenBlank(), activity::enterBlankScreen);
    }

    private View toggle(Dialog sheet, LinearLayout row, int title, int iconId, boolean on, Runnable callback) {
        ImageView item = new ImageView(theme);
        item.setImageDrawable(icon(iconId, on ? R.color.terminal_ui_accent : R.color.terminal_ui_text));
        item.setScaleType(ImageView.ScaleType.CENTER);
        item.setBackgroundResource(on ? R.drawable.terminal_ui_toggle_on : R.drawable.terminal_ui_pill);
        item.setFocusable(true);
        item.setSelected(on);
        CharSequence label = activity.getText(title);
        item.setContentDescription(label);
        ViewCompat.setTooltipText(item, label);
        ViewCompat.setStateDescription(item, activity.getString(on ? R.string.state_toggle_on : R.string.state_toggle_off));
        item.setOnClickListener(v -> {
            sheet.dismiss();
            callback.run();
        });
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, size(R.dimen.terminal_ui_touch_target), 1);
        if (row.getChildCount() > 0) params.setMarginStart(size(R.dimen.terminal_ui_gap));
        row.addView(item, params);
        return item;
    }

    /** One line of the action list: icon + single-line label. */
    private void menuRow(Dialog sheet, LinearLayout content, int title, int iconId, Runnable callback) {
        TextView item = textRow(content, activity.getString(title), R.color.terminal_ui_text, () -> {
            sheet.dismiss();
            callback.run();
        });
        item.setCompoundDrawablesRelativeWithIntrinsicBounds(icon(iconId, R.color.terminal_ui_secondary), null, null, null);
        item.setCompoundDrawablePadding(size(R.dimen.terminal_ui_padding));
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
        sessionRows.removeAllViews();
        heading(sessionRows, activity.getString(R.string.terminal_menu_open_sessions));
        new QuickSessionList(activity, this, service, savedHosts, host, remote).render(sessionRows);
        if (host != null && remote.isEmpty() && remoteStatus != 0) {
            TextView status = label(activity.getString(remoteStatus), R.dimen.home_text_secondary,
                R.color.terminal_ui_secondary);
            status.setPaddingRelative(size(R.dimen.home_row_padding), 0, 0, size(R.dimen.terminal_ui_gap));
            sessionRows.addView(status);
        }
        TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
        if (host != null) {
            SshHost target = QuickSessionList.savedHost(savedHosts, host);
            textRow(sessionRows, activity.getString(R.string.terminal_menu_new_on_host, target.displayName()),
                R.color.terminal_ui_accent, () -> {
                    dismiss();
                    activity.newSshSession(target);
                });
        }
        TextView local = textRow(sessionRows, activity.getString(R.string.terminal_menu_new_local),
            R.color.terminal_ui_accent, () -> {
                dismiss();
                sessions.addNewSession(false, null);
            });
        local.setOnLongClickListener(v -> {
            dismiss();
            TextInputDialogUtils.textInput(activity, R.string.title_create_named_session, null,
                R.string.action_create_named_session_confirm, name -> sessions.addNewSession(false, name),
                R.string.action_new_session_failsafe, name -> sessions.addNewSession(true, name),
                -1, null, null);
            return true;
        });
    }

    /** Opens a server session that has no terminal here yet. */
    void openRemote(RemoteMuxSession session) {
        if (changingRemote || host == null || dialog == null || !dialog.isShowing()) return;
        SshHost target = host;
        dismiss();
        activity.runSshSession(session.name + " · " + target.displayName(), RemoteMuxClient.attachScript(target, session));
    }

    void showRemoteActions(View anchor, RemoteMuxSession session) {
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
                onRemoteLoaded(sessions, failed);
            });
        };
        if (operation == null) remoteProbe = worker.submit(requestWork);
        else worker.execute(requestWork);
    }

    private void onRemoteLoaded(List<RemoteMuxSession> sessions, boolean changeFailed) {
        changingRemote = false;
        if (changeFailed) activity.showToast(activity.getString(R.string.quick_sessions_operation_error), true);
        int oldStatus = remoteStatus;
        boolean changed = sessions != null && !sameSnapshot(remote, sessions);
        if (sessions == null) {
            remoteStatus = R.string.quick_sessions_remote_error;
        } else {
            remote = sessions;
            remoteStatus = 0;
        }
        if (oldStatus != remoteStatus || changed) refresh();
        main.removeCallbacks(poll);
        main.postDelayed(poll, POLL_MS);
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

    /** A full-width, single-line, at least 48dp tall tappable text row. */
    TextView textRow(LinearLayout list, String text, int color, Runnable action) {
        TextView row = label(text, R.dimen.home_text_body, color);
        row.setSingleLine(true);
        row.setEllipsize(TextUtils.TruncateAt.END);
        row.setMinHeight(size(R.dimen.terminal_ui_touch_target));
        int padding = size(R.dimen.home_row_padding);
        row.setPaddingRelative(padding, 0, padding, 0);
        row.setBackgroundResource(R.drawable.terminal_ui_text_button);
        row.setFocusable(true);
        row.setOnClickListener(v -> action.run());
        list.addView(row, new LinearLayout.LayoutParams(-1, -2));
        return row;
    }

    private void heading(LinearLayout list, String title) {
        TextView heading = label(title, R.dimen.home_text_section, R.color.terminal_ui_secondary);
        heading.setTypeface(null, Typeface.BOLD);
        int padding = size(R.dimen.home_row_padding);
        heading.setPadding(padding, size(R.dimen.terminal_ui_gap), padding, size(R.dimen.terminal_ui_gap));
        ViewCompat.setAccessibilityHeading(heading, true);
        list.addView(heading);
    }

    private void divider(LinearLayout content) {
        View line = new View(activity);
        line.setBackgroundColor(color(R.color.terminal_ui_card));
        line.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, size(R.dimen.quick_menu_divider));
        params.topMargin = size(R.dimen.terminal_ui_gap);
        params.bottomMargin = size(R.dimen.terminal_ui_gap);
        content.addView(line, params);
    }

    Drawable icon(int id, int tint) {
        Drawable drawable = DrawableCompat.wrap(ContextCompat.getDrawable(theme, id)).mutate();
        DrawableCompat.setTintList(drawable, ColorStateList.valueOf(color(tint)));
        return drawable;
    }

    int size(int id) {
        return activity.getResources().getDimensionPixelSize(id);
    }

    TextView label(String text, int textSize, int color) {
        TextView view = new TextView(theme);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, activity.getResources().getDimension(textSize));
        view.setTextColor(color(color));
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(activity);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    int color(int id) {
        return ContextCompat.getColor(activity, id);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
