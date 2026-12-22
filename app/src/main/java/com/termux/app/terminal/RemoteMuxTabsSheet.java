package com.termux.app.terminal;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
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
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.ssh.RemoteMuxClient;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.RemoteMuxWindow;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.io.IOException;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

public final class RemoteMuxTabsSheet {
    private static final long REFRESH_MS = 2000;

    private final TermuxActivity activity;
    private final Context theme;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService worker = Executors.newSingleThreadExecutor();

    private Sheet open;

    public RemoteMuxTabsSheet(TermuxActivity activity) {
        this.activity = activity;
        theme = new ContextThemeWrapper(activity, R.style.Theme_TermuxApp_ExtraKeys);
    }

    public void show(TermuxSession session) {
        if (open != null || session == null || activity.isShowingHome() || activity.getAppLock().isLocked()
            || activity.isFinishing() || activity.isDestroyed() || worker.isShutdown()) return;
        SshHost host = SshLauncher.sessionHost(activity, session);
        if (host == null) {
            activity.showToast(activity.getString(R.string.amux_tabs_no_host), false);
            return;
        }
        open = new Sheet(session.getTerminalSession(), host, SshLauncher.sessionScript(session));
        open.show();
    }

    public void onTerminalChanged() {
        if (open != null && (open.terminal != activity.getCurrentSession() || !open.terminal.isRunning())) dismiss();
    }

    /** Resume a poll paused while the activity was stopped. */
    public void onActivityVisible() {
        if (open != null && open.paused) {
            open.paused = false;
            open.refresh();
        }
    }

    public void dismiss() {
        if (open != null) open.close();
    }

    public void destroy() {
        dismiss();
        worker.shutdownNow();
        main.removeCallbacksAndMessages(null);
    }

    private final class Sheet {
        final Dialog dialog = new Dialog(theme);
        final LinearLayout rows = new LinearLayout(theme);
        final TextView status = new TextView(theme);
        final TerminalSession terminal;
        final SshHost host;
        final String script;
        final Runnable poll = this::refresh;

        private RemoteMuxSession target;
        private boolean resolved;
        private boolean selecting;
        private boolean paused;
        private Future<?> request;
        private List<RemoteMuxWindow> windows = Collections.emptyList();

        Sheet(TerminalSession terminal, SshHost host, String script) {
            this.terminal = terminal;
            this.host = host;
            this.script = script;
        }

        void show() {
            dialog.setOwnerActivity(activity);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            LinearLayout surface = new LinearLayout(theme);
            surface.setOrientation(LinearLayout.VERTICAL);
            surface.setBackgroundColor(color(R.color.extra_keys_surface));
            surface.setPadding(dp(16), dp(8), dp(16), dp(12));

            TextView title = new TextView(theme);
            title.setText(R.string.amux_tabs);
            title.setTextColor(color(R.color.terminal_home_text));
            title.setTextSize(20);
            title.setGravity(Gravity.CENTER_VERTICAL);
            ViewCompat.setAccessibilityHeading(title, true);
            surface.addView(title, new LinearLayout.LayoutParams(-1, dp(48)));
            status.setText(R.string.amux_tabs_loading);
            status.setTextColor(color(R.color.terminal_home_secondary));
            ViewCompat.setAccessibilityLiveRegion(status, ViewCompat.ACCESSIBILITY_LIVE_REGION_POLITE);
            surface.addView(status);

            ScrollView scroll = new ScrollView(theme);
            rows.setOrientation(LinearLayout.VERTICAL);
            scroll.addView(rows);
            surface.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
            dialog.setContentView(surface);
            Window window = dialog.getWindow();
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setGravity(Gravity.BOTTOM);
            window.setDimAmount(0.45f);
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN);
            dialog.setOnDismissListener(d -> close());
            dialog.show();
            window.setLayout(-1, Math.min(dp(400), activity.getWindow().getDecorView().getHeight() * 2 / 3));
            refresh();
        }

        void close() {
            if (open != this) return;
            open = null;
            main.removeCallbacks(poll);
            if (request != null) request.cancel(true);
            dialog.dismiss();
        }

        private boolean isCurrent() {
            return open == this && dialog.isShowing() && terminal == activity.getCurrentSession()
                && terminal.isRunning() && !activity.getAppLock().isLocked();
        }

        private void refresh() {
            if (!isCurrent()) {
                close();
                return;
            }
            if (selecting) return;
            if (!activity.isVisible()) {
                // Screen off/background: stop polling the host until the activity is visible again.
                paused = true;
                return;
            }
            main.postDelayed(poll, REFRESH_MS);
            if (request != null) return;
            Context context = activity.getApplicationContext();
            boolean alreadyResolved = resolved;
            RemoteMuxSession previous = target;
            request = worker.submit(() -> {
                try {
                    RemoteMuxSession attached = alreadyResolved ? previous : RemoteMuxClient.attachedSession(context, host, script);
                    List<RemoteMuxWindow> result = RemoteMuxClient.listWindows(context, host, attached);
                    main.post(() -> {
                        if (!isCurrent() || selecting) return;
                        request = null;
                        target = attached;
                        resolved = true;
                        status.setText(result.isEmpty() ? activity.getString(R.string.amux_tabs_empty) : "");
                        render(result);
                    });
                } catch (IOException | RuntimeException e) {
                    main.post(() -> {
                        if (!isCurrent() || selecting) return;
                        request = null;
                        status.setText(R.string.amux_tabs_error);
                        render(Collections.emptyList());
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }

        private void render(List<RemoteMuxWindow> result) {
            status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);
            if (windows.equals(result)) return;
            windows = result;
            rows.removeAllViews();
            for (RemoteMuxWindow window : result) {
                TextView row = new TextView(theme);
                row.setText(activity.getString(window.hasAlert ? R.string.amux_tabs_alert_row : R.string.amux_tabs_row,
                    window.index, window.name));
                row.setTextSize(16);
                row.setTextColor(color(window.active ? R.color.extra_keys_accent : R.color.terminal_home_text));
                if (window.active) row.setTypeface(null, Typeface.BOLD);
                row.setSelected(window.active);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setSingleLine(true);
                row.setEllipsize(TextUtils.TruncateAt.END);
                row.setFocusable(true);
                TypedValue background = new TypedValue();
                if (theme.getTheme().resolveAttribute(android.R.attr.selectableItemBackground, background, true)) {
                    row.setBackgroundResource(background.resourceId);
                }
                if (window.active || window.hasAlert) {
                    ViewCompat.setStateDescription(row, activity.getString(window.active
                        ? (window.hasAlert ? R.string.amux_tabs_active_alert : R.string.amux_tabs_active)
                        : R.string.amux_tabs_alert));
                }
                row.setOnClickListener(v -> select(window.index));
                rows.addView(row, new LinearLayout.LayoutParams(-1, dp(48)));
            }
        }

        private void select(int index) {
            if (!isCurrent() || selecting) return;
            selecting = true;
            main.removeCallbacks(poll);
            if (request != null) request.cancel(true);
            Context context = activity.getApplicationContext();
            RemoteMuxSession attached = target;
            request = worker.submit(() -> {
                try {
                    RemoteMuxClient.selectWindow(context, host, attached, index);
                    main.post(this::close);
                } catch (IOException | RuntimeException e) {
                    main.post(() -> {
                        if (!isCurrent()) return;
                        activity.showToast(activity.getString(R.string.amux_tabs_select_error), false);
                        selecting = false;
                        request = null;
                        refresh();
                    });
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
        }
    }

    private int color(int id) {
        return ContextCompat.getColor(activity, id);
    }

    private int dp(int value) {
        return Math.round(value * activity.getResources().getDisplayMetrics().density);
    }
}
