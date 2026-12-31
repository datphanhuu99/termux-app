package com.termux.app.sysinfo;

import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.ssh.SshHost;
import com.termux.terminal.TerminalSession;

/**
 * TMX-109: wires the floating machine-info button into the activity. One refresh() decides from the
 * activity state whether the probe channel may run, so every lifecycle hook just calls it.
 */
public final class SysInfoController implements SysInfoPoller.Listener {
    private final TermuxActivity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SysInfoPrefs prefs;
    private final SysInfoPoller poller;
    private final SysInfoButton button;
    private final SysInfoSheet sheet;
    private final SysInfoBackoff backoff = new SysInfoBackoff();
    private final Runnable retry = this::refresh;
    private boolean lost;
    private String status;
    private SshHost host;
    private SysInfo latest;

    public SysInfoController(TermuxActivity activity) {
        this.activity = activity;
        prefs = new SysInfoPrefs(activity);
        poller = new SysInfoPoller(new SysInfoSsh(activity), this);
        sheet = new SysInfoSheet(activity, this::refresh, this::retryNow);
        button = new SysInfoButton(activity, prefs, this::openSheet, this::hideForCurrent);
        ViewGroup parent = (ViewGroup) activity.findViewById(R.id.activity_termux_root_relative_layout).getParent();
        button.attachTo(parent);
    }

    /** The probe runs only while the activity is visible on an unlocked SSH terminal session whose button is not hidden. */
    static boolean shouldPoll(boolean activityVisible, boolean showingHome, boolean locked,
                              boolean sessionRunning, boolean hasHost, boolean hidden) {
        return activityVisible && !showingHome && !locked && sessionRunning && hasHost && !hidden;
    }

    public void refresh() {
        TerminalSession session = activity.getCurrentSession();
        SshHost current = activity.isShowingHome() ? null : activity.getSshHost(session);
        boolean hidden = current != null && prefs.isHidden(current);
        boolean running = session != null && session.isRunning();
        boolean poll = shouldPoll(activity.isVisible(), activity.isShowingHome(), activity.getAppLock().isLocked(),
            running, current != null, hidden);
        if (!poll) {
            main.removeCallbacks(retry);
            poller.stop();
            sheet.dismiss();
            host = null;
            latest = null;
            lost = false;
            status = null;
            backoff.reset();
            button.setVisibility(android.view.View.GONE);
            return;
        }
        if (!current.equals(host)) {
            latest = null;
            lost = false;
            backoff.reset();
            button.render(null, false, true);
        }
        host = current;
        button.setVisibility(android.view.View.VISIBLE);
        poller.start(current);
    }

    private void retryNow() {
        main.removeCallbacks(retry);
        backoff.reset();
        lost = false;
        button.render(null, false, true);
        status = null;
        sheet.setStatus(null, false);
        refresh();
    }

    public boolean isHiddenForCurrent() {
        SshHost current = activity.getSshHost(activity.getCurrentSession());
        return !activity.isShowingHome() && current != null && prefs.isHidden(current);
    }

    public void showForCurrent() {
        SshHost current = activity.getSshHost(activity.getCurrentSession());
        if (current == null) return;
        prefs.setHidden(current, false);
        refresh();
    }

    public void onDestroy() {
        main.removeCallbacks(retry);
        poller.stop();
        sheet.dismiss();
    }

    private void hideForCurrent() {
        if (host == null) return;
        SshHost hiding = host;
        prefs.setHidden(hiding, true);
        refresh();
        com.google.android.material.snackbar.Snackbar.make(button.getRootView(), R.string.sysinfo_hidden_toast,
            com.google.android.material.snackbar.Snackbar.LENGTH_LONG)
            .setAction(R.string.sysinfo_undo, v -> {
                prefs.setHidden(hiding, false);
                refresh();
            }).show();
    }

    private void openSheet() {
        if (host == null) return;
        sheet.show(host.displayName(), latest);
        sheet.setStatus(status, lost);
    }

    @Override
    public void onInfo(SysInfo info) {
        main.post(() -> {
            if (host == null) return;
            latest = info;
            lost = false;
            backoff.reset();
            boolean unsupported = !info.hasData();
            button.render(info, unsupported, false);
            status = unsupported ? activity.getString(R.string.sysinfo_unsupported_detail) : null;
            sheet.setStatus(status, false);
            sheet.update(info);
        });
    }

    @Override
    public void onLost() {
        main.post(() -> {
            latest = null;
            lost = true;
            long delay = backoff.nextDelayMs();
            button.render(null, false, false);
            sheet.update(null);
            status = activity.getString(R.string.sysinfo_lost, (int) (delay / 1000));
            sheet.setStatus(status, true);
            main.removeCallbacks(retry);
            main.postDelayed(retry, delay);
        });
    }
}
