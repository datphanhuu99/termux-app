package com.termux.app.home;

import android.content.Intent;

import androidx.annotation.Nullable;

import com.termux.R;
import com.termux.app.TermuxActivity;
import com.termux.app.TermuxService;
import com.termux.app.crash.CrashReporter;
import com.termux.app.ssh.SshCommandBuilder;
import com.termux.app.ssh.SshHost;
import com.termux.app.activities.SshHostsActivity;
import com.termux.app.ssh.SshLauncher;
import com.termux.app.ssh.SshSessionPicker;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

/** Starts local/SSH sessions (after bootstrap) and records opened sessions for the Home history. */
public final class SessionOpener {

    private final TermuxActivity mActivity;

    public SessionOpener(TermuxActivity activity) {
        mActivity = activity;
    }

    public void createLocalSession(boolean failsafe, String name) {
        CrashReporter.action("Create local session");
        mActivity.prepareSession(() -> mActivity.getTermuxTerminalSessionClient().addNewSession(failsafe, name));
    }

    /** Re-open a running session of the host, otherwise let the user pick an amux session and connect. */
    public void openSshHost(SshHost host) {
        TerminalSession live = TermuxHomeView.findRunningHost(mActivity.getTermuxService(), host);
        if (live != null) {
            mActivity.openSession(live);
            return;
        }
        SshSessionPicker.show(mActivity, host, chosen -> {
            TerminalSession existing = TermuxHomeView.findRunningHost(mActivity.getTermuxService(), chosen);
            if (existing != null) mActivity.openSession(existing);
            else runSshSession("ssh:" + chosen.displayName() + sessionSuffix(host, chosen),
                SshCommandBuilder.connectScript(chosen));
        });
    }

    private static String sessionSuffix(SshHost saved, SshHost chosen) {
        return saved.sessionName.equals(chosen.sessionName) ? "" : " [" + chosen.sessionName + "]";
    }

    /** Result of {@link SshHostsActivity}: start the session it asked for. */
    public void launchSshAction(Intent data) {
        String name = data.getStringExtra(SshHostsActivity.EXTRA_SESSION_NAME);
        String script = data.getStringExtra(SshHostsActivity.EXTRA_SESSION_SCRIPT);
        if (name != null && script != null) runSshSession(name, script);
    }

    public void runSshSession(String name, String script) {
        CrashReporter.action("Start SSH session");
        mActivity.prepareSession(() -> {
            if (!mActivity.getTermuxTerminalSessionClient().canAddSession()) return;
            TerminalSession created = SshLauncher.createSession(mActivity.getTermuxService(), name, script);
            if (created != null) {
                mActivity.openSession(created);
            } else {
                mActivity.showToast(mActivity.getString(R.string.error_home_ssh_start), true);
            }
        });
    }

    /** The saved SSH host a terminal session is connected to, or null for local sessions. */
    @Nullable
    public SshHost sshHost(@Nullable TerminalSession session) {
        TermuxService service = mActivity.getTermuxService();
        if (service == null || session == null) return null;
        TermuxSession item = service.getTermuxSessionForTerminalSession(session);
        return item == null ? null : SshLauncher.sessionHost(mActivity, item);
    }

    /** Remember a selected SSH or local shell session in the Home history. */
    public void recordSelected(TerminalSession session) {
        TermuxService service = mActivity.getTermuxService();
        TermuxSession item = service.getTermuxSessionForTerminalSession(session);
        if (item == null) return;
        SshHost host = SshLauncher.sessionHost(mActivity, item);
        if (host != null) {
            RecentSessions.record(mActivity, new RecentSessions.Entry(session.mHandle, host.displayName(),
                SshLauncher.hostKey(host), false));
        } else if (TermuxHomeView.isLocalShell(item)) {
            RecentSessions.record(mActivity, new RecentSessions.Entry(session.mHandle,
                TermuxHomeView.sessionName(mActivity, session, service.getIndexOfSession(session) + 1),
                "", item.getExecutionCommand().isFailsafe));
        }
    }
}
