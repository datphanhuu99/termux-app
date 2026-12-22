package com.termux.app.terminal;

import android.graphics.Typeface;
import android.text.TextUtils;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.core.view.ViewCompat;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.home.TermuxHomeView;
import com.termux.app.ssh.RemoteMuxSession;
import com.termux.app.ssh.SshHost;
import com.termux.app.ssh.SshLauncher;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * TMX-87: rows of the merged "Open sessions" list. Each open terminal appears once as
 * "● host · tmux name" (current host first); server sessions not open yet follow as "○ … (on server)".
 */
final class QuickSessionList {

    private final TermuxActivity activity;
    private final QuickSessionSheet sheet;
    private final TermuxService service;
    private final List<SshHost> savedHosts;
    @Nullable private final SshHost host;
    private final List<RemoteMuxSession> remote;
    /** Server session names already open on the current host. */
    private final Set<String> openOnHost = new HashSet<>();
    private final Set<String> attachedKeys = new HashSet<>();

    QuickSessionList(TermuxActivity activity, QuickSessionSheet sheet, TermuxService service,
                     List<SshHost> savedHosts, @Nullable SshHost host, List<RemoteMuxSession> remote) {
        this.activity = activity;
        this.sheet = sheet;
        this.service = service;
        this.savedHosts = savedHosts;
        this.host = host;
        this.remote = remote;
    }

    void render(LinearLayout list) {
        List<TermuxSession> first = new ArrayList<>();
        List<TermuxSession> rest = new ArrayList<>();
        for (TermuxSession item : service.getTermuxSessions()) {
            SshHost sessionHost = SshLauncher.findSessionHost(item, savedHosts);
            boolean current = host == null ? sessionHost == null && !SshLauncher.isManagedSshSession(item)
                : sameMachine(host, sessionHost);
            (current ? first : rest).add(item);
        }
        first.addAll(rest);
        List<TermuxSession> all = service.getTermuxSessions();
        for (TermuxSession item : first) openRow(list, item, all.indexOf(item));
        for (RemoteMuxSession session : remote) {
            if (attachedKeys.contains(session.key()) || openOnHost.contains(session.name)) continue;
            TextView row = sheet.textRow(list, activity.getString(R.string.terminal_menu_server_row,
                host.displayName(), session.name), R.color.terminal_ui_secondary, () -> sheet.openRemote(session));
            if (session.canModify()) row.setOnLongClickListener(v -> {
                sheet.showRemoteActions(v, session);
                return true;
            });
        }
    }

    private void openRow(LinearLayout list, TermuxSession item, int index) {
        TerminalSession session = item.getTerminalSession();
        String name = TermuxHomeView.sessionName(activity, session, index + 1);
        SshHost sessionHost = SshLauncher.findSessionHost(item, savedHosts);
        String title;
        String spoken = name;
        if (sessionHost != null) {
            String remoteName = remoteName(item, sessionHost, name);
            spoken = remoteName;
            title = activity.getString(R.string.terminal_menu_session_row, savedHost(savedHosts, sessionHost)
                .displayName(), remoteName);
        } else {
            title = activity.getString(R.string.terminal_menu_local_row, name);
        }
        if (!session.isRunning()) title = activity.getString(R.string.terminal_menu_ended_suffix, title);
        boolean current = session == activity.getCurrentSession();
        boolean unread = !current && service.hasSessionActivity(session);

        LinearLayout line = new LinearLayout(activity);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackgroundResource(current ? R.drawable.terminal_ui_selected : R.drawable.terminal_ui_text_button);
        TextView label = sheet.textRow(line, title, unread ? R.color.terminal_ui_accent : R.color.terminal_ui_text, () -> {
            sheet.dismiss();
            activity.openSession(session);
        });
        label.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        label.setTypeface(null, current ? Typeface.BOLD : Typeface.NORMAL);
        label.setEllipsize(TextUtils.TruncateAt.MIDDLE);
        label.setSelected(current);
        ViewCompat.setStateDescription(label, current ? activity.getString(R.string.quick_sessions_current)
            : unread ? activity.getString(R.string.terminal_menu_session_activity) : null);
        label.setOnLongClickListener(v -> {
            sheet.dismiss();
            activity.showSessionActions(session, index);
            return true;
        });

        TextView close = sheet.label(activity.getString(R.string.terminal_menu_close_mark), R.dimen.home_text_body,
            R.color.terminal_ui_secondary);
        close.setGravity(Gravity.CENTER);
        close.setFocusable(true);
        close.setBackgroundResource(R.drawable.terminal_ui_text_button);
        close.setContentDescription(activity.getString(R.string.quick_sessions_close_for, spoken));
        close.setOnClickListener(v -> close(list, session, name));
        int touch = sheet.size(R.dimen.terminal_ui_touch_target);
        line.addView(close, new LinearLayout.LayoutParams(touch, touch));
        list.addView(line, new LinearLayout.LayoutParams(-1, -2));
    }

    /** The multiplexer session name shown for an SSH terminal; also marks it as open on the current host. */
    private String remoteName(TermuxSession item, SshHost sessionHost, String fallback) {
        boolean onHost = sameMachine(host, sessionHost);
        if (onHost) {
            for (RemoteMuxSession session : remote) {
                // Sessions opened from this list attach by id instead of by name.
                if (!SshLauncher.matchesRemoteSession(item, host, session)) continue;
                attachedKeys.add(session.key());
                return session.name;
            }
        }
        String name = SshLauncher.remoteSessionName(item, savedHost(savedHosts, sessionHost));
        if (name == null && SshLauncher.matchesHost(item, sessionHost)) name = sessionHost.sessionName;
        if (name == null) return fallback;
        if (onHost) openOnHost.add(name);
        return name;
    }

    private void close(LinearLayout list, TerminalSession session, String name) {
        TermuxTerminalSessionActivityClient sessions = activity.getTermuxTerminalSessionClient();
        if (session.isRunning()) {
            sessions.confirmCloseSession(session, name);
        } else {
            sessions.removeFinishedSession(session);
            list.post(sheet::refresh);
        }
    }

    /** The saved profile for the machine of {@code host} (session name may differ), or {@code host} itself. */
    static SshHost savedHost(List<SshHost> saved, SshHost host) {
        for (SshHost candidate : saved) {
            if (sameMachine(candidate, host)) return candidate;
        }
        return host;
    }

    static boolean sameMachine(@Nullable SshHost a, @Nullable SshHost b) {
        return a != null && b != null && a.user.equals(b.user) && a.host.equals(b.host) && a.port == b.port;
    }
}
