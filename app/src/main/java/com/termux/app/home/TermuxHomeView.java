package com.termux.app.home;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import androidx.core.content.ContextCompat;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshHostStore;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.List;

/** Home actions, saved hosts, and local session history. */
public final class TermuxHomeView extends ScrollView {
    private final LinearLayout content;

    public TermuxHomeView(Context context, AttributeSet attrs) {
        super(context, attrs);
        setFillViewport(true);
        setBackgroundColor(color(R.color.extra_keys_surface));
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(24));
        addView(content);
    }

    public void render(TermuxActivity activity) {
        TermuxService service = activity.getTermuxService();
        content.removeAllViews();
        content.addView(heading(R.string.title_termux_home, 26, 0));
        if (service != null && !service.isTermuxSessionsEmpty()) {
            action(R.string.action_home_resume_terminal, activity::resumeTerminal, true);
        }
        action(R.string.action_home_new_local, () -> activity.createLocalSession(false, null),
            service != null);
        action(R.string.action_home_new_host, () -> activity.openSshHosts(true), true);
        action(R.string.files_title, () -> com.termux.app.files.FileBrowserActivity.open(activity, null), true);
        action(R.string.remote_android_title, () -> activity.startActivity(
            new android.content.Intent(activity, com.termux.app.remote.RemoteAndroidActivity.class)), true);
        action(R.string.action_open_settings, activity::openSettings, true);

        List<SshHost> hosts = SshHostStore.load(activity);
        content.addView(heading(R.string.title_ssh_hosts, 18, 16));
        if (hosts.isEmpty()) empty(R.string.msg_home_no_hosts);
        for (SshHost host : hosts) {
            TerminalSession live = findRunningHost(service, host);
            String endpoint = getResources().getString(R.string.label_home_ssh_address,
                host.user, host.host, host.port, host.sessionName);
            row(host.displayName(), endpoint, live != null ? R.string.status_home_ssh_active
                : service == null ? R.string.msg_home_loading_sessions : R.string.status_home_ssh_idle,
                live != null, service == null ? null : () -> activity.openSshHost(host));
        }
        action(R.string.action_home_manage_hosts, () -> activity.openSshHosts(false), true);
        if (!hosts.isEmpty()) action(R.string.files_browse_host, () -> chooseHostFiles(activity, hosts), true);

        content.addView(heading(R.string.title_home_local_sessions, 18, 16));
        boolean foundLocal = false;
        if (service != null) {
            int position = 0;
            for (TermuxSession item : service.getTermuxSessions()) {
                position++;
                TerminalSession session = item.getTerminalSession();
                if (!isLocalShell(item) || !session.isRunning()) continue;
                foundLocal = true;
                row(sessionName(activity, session, position), null, R.string.status_home_running, true,
                    () -> activity.openSession(session));
            }
        }
        if (!foundLocal) empty(service == null ? R.string.msg_home_loading_sessions : R.string.msg_home_no_running);

        content.addView(heading(R.string.title_home_recent_sessions, 18, 16));
        List<RecentSessions.Entry> recent = RecentSessions.load(activity);
        if (recent.isEmpty()) empty(R.string.msg_home_no_recent);
        for (RecentSessions.Entry entry : recent) {
            TerminalSession session = service == null ? null : service.getTerminalSessionForHandle(entry.handle);
            SshHost host = null;
            for (SshHost candidate : hosts) {
                if (SshLauncher.hostKey(candidate).equals(entry.hostKey)) {
                    host = candidate;
                    break;
                }
            }
            if (session != null) {
                boolean running = session.isRunning();
                String name = session.mSessionName == null || session.mSessionName.isEmpty()
                    ? entry.name : session.mSessionName;
                row(name, null, running ? R.string.status_home_running : R.string.status_home_transcript, running,
                    () -> activity.openSession(session));
            } else if (service == null) {
                row(entry.name, null, R.string.msg_home_loading_sessions, false, null);
            } else if (host != null) {
                SshHost savedHost = host;
                row(host.displayName(), null, R.string.status_home_reconnect, false,
                    () -> activity.openSshHost(savedHost));
            } else if (entry.hostKey.isEmpty()) {
                row(entry.name, null, R.string.status_home_ended, false,
                    () -> activity.createLocalSession(entry.failsafe, entry.name));
            } else {
                row(entry.name, null, R.string.status_home_host_unavailable, false, null);
            }
        }
    }

    private void chooseHostFiles(TermuxActivity activity, List<SshHost> hosts) {
        String[] names = new String[hosts.size()];
        for (int i = 0; i < names.length; i++) names[i] = hosts.get(i).displayName();
        new android.app.AlertDialog.Builder(activity, R.style.TermuxTerminalLinkDialog)
            .setTitle(R.string.files_browse_host)
            .setItems(names, (d, w) -> com.termux.app.files.FileBrowserActivity.open(activity, hosts.get(w)))
            .show();
    }

    public static String sessionName(Context context, TerminalSession session, int number) {
        return session.mSessionName == null || session.mSessionName.isEmpty()
            ? context.getString(R.string.label_terminal_numbered_session, number) : session.mSessionName;
    }

    public static boolean isLocalShell(TermuxSession session) {
        return session.isDefaultShell() && !session.getExecutionCommand().isPluginExecutionCommand;
    }

    public static TerminalSession findRunningHost(TermuxService service, SshHost host) {
        if (service != null) {
            for (TermuxSession item : service.getTermuxSessions()) {
                if (item.getTerminalSession().isRunning() && SshLauncher.matchesHost(item, host))
                    return item.getTerminalSession();
            }
        }
        return null;
    }

    private TextView heading(int title, int size, int topPadding) {
        TextView view = text(getResources().getString(title), size, R.color.terminal_home_text);
        view.setTypeface(null, Typeface.BOLD);
        view.setPadding(0, dp(topPadding), 0, dp(8));
        ViewCompat.setAccessibilityHeading(view, true);
        return view;
    }

    private void action(int title, Runnable action, boolean enabled) {
        Button button = new Button(getContext());
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(15);
        button.setTextColor(color(enabled ? R.color.extra_keys_accent : R.color.terminal_home_secondary));
        button.setBackgroundTintList(null);
        button.setStateListAnimator(null);
        button.setEnabled(enabled);
        button.setGravity(Gravity.CENTER_VERTICAL);
        button.setMinHeight(dp(48));
        button.setPadding(dp(12), dp(6), dp(12), dp(6));
        addCard(button, enabled ? action : null);
    }

    private void empty(int message) {
        TextView view = text(getResources().getString(message), 14, R.color.terminal_home_secondary);
        view.setPadding(0, dp(4), 0, dp(8));
        content.addView(view);
    }

    private void row(String name, String detail, int status, boolean active, Runnable action) {
        LinearLayout card = new LinearLayout(getContext());
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(12), dp(10), dp(12), dp(10));
        card.setMinimumHeight(dp(48));
        card.addView(text(name, 16, R.color.terminal_home_text));
        if (detail != null) card.addView(text(detail, 13, R.color.terminal_home_secondary));
        card.addView(text(getResources().getString(status), 13,
            active ? R.color.extra_keys_accent : R.color.terminal_home_secondary));
        ViewCompat.setScreenReaderFocusable(card, true);
        addCard(card, action);
    }

    private void addCard(View card, Runnable action) {
        GradientDrawable surface = new GradientDrawable();
        surface.setColor(color(R.color.terminal_home_card));
        surface.setCornerRadius(dp(8));
        card.setBackground(action == null ? surface : new RippleDrawable(
            ColorStateList.valueOf(color(R.color.extra_keys_pressed)), surface, null));
        if (action != null) {
            card.setFocusable(true);
            card.setOnClickListener(v -> action.run());
        }
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(6);
        content.addView(card, params);
    }

    private TextView text(String label, int size, int color) {
        TextView view = new TextView(getContext());
        view.setText(label);
        view.setTextSize(size);
        view.setTextColor(color(color));
        return view;
    }

    private int color(int resource) {
        return ContextCompat.getColor(getContext(), resource);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
