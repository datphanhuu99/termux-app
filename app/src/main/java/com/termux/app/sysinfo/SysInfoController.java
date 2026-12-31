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
    /** Pause before reconnecting after the channel dropped while still wanted. */
    private static final long RETRY_MS = 10_000;

    private final TermuxActivity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final SysInfoPrefs prefs;
    private final SysInfoPoller poller;
    private final SysInfoButton button;
    private final SysInfoSheet sheet;
    private final Runnable retry = this::refresh;
    private SshHost host;
    private SysInfo latest;

    public SysInfoController(TermuxActivity activity) {
        this.activity = activity;
        prefs = new SysInfoPrefs(activity);
        poller = new SysInfoPoller(new SysInfoSsh(activity), this);
        sheet = new SysInfoSheet(activity, this::refresh);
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
            button.setVisibility(android.view.View.GONE);
            return;
        }
        if (!current.equals(host)) {
            latest = null;
            button.render(null);
        }
        host = current;
        button.setVisibility(android.view.View.VISIBLE);
        poller.start(current);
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
        prefs.setHidden(host, true);
        android.widget.Toast.makeText(activity, R.string.sysinfo_hidden_toast, android.widget.Toast.LENGTH_LONG).show();
        refresh();
    }

    private void openSheet() {
        if (host != null) sheet.show(host.displayName(), latest);
    }

    @Override
    public void onInfo(SysInfo info) {
        main.post(() -> {
            if (host == null) return;
            latest = info;
            button.render(info);
            sheet.update(info);
        });
    }

    @Override
    public void onLost() {
        main.post(() -> {
            latest = null;
            button.render(null);
            sheet.update(null);
            main.removeCallbacks(retry);
            main.postDelayed(retry, RETRY_MS);
        });
    }
}
