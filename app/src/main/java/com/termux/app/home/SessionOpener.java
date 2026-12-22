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

    /** TMX-83: let the user resume an open session, join another server session or start a new one. */
    public void openSshHost(SshHost host) {
        HostSessionPicker.show(mActivity, host, chosen -> connect(host, chosen));
    }

    /** TMX-86: the "+" on a host row / in the quick menu: a new session under an unused name. */
    public void newSshSession(SshHost host) {
        CrashReporter.action("New SSH session");
        HostSessionPicker.createNew(mActivity, host, chosen -> connect(host, chosen));
    }

    private void connect(SshHost host, SshHost chosen) {
        TerminalSession existing = TermuxHomeView.findRunningHost(mActivity.getTermuxService(), chosen);
        if (existing != null) mActivity.openSession(existing);
        else runSshSession("ssh:" + chosen.displayName() + sessionSuffix(host, chosen),
            SshCommandBuilder.connectScript(chosen));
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
}
