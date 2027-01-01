package com.termux.app.ssh;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import com.termux.app.TermuxService;
import com.termux.app.terminal.ScpTransfer;
import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.TermuxConstants.TERMUX_APP.TERMUX_SERVICE;
import com.termux.shared.termux.shell.command.runner.terminal.TermuxSession;
import com.termux.terminal.TerminalSession;

import java.util.Collections;
import java.util.List;

/** Starts a new foreground Termux session running a bash script and switches to it. */
public final class SshLauncher {

    private static final String BASH = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash";

    private SshLauncher() {}

    /** Launch from the foreground activity through its already-bound service. */
    public static TerminalSession createSession(TermuxService service, String name, String script) {
        TermuxSession session = service.createTermuxSession(BASH,
            new String[]{"-c", script}, null,
            TermuxConstants.TERMUX_HOME_DIR_PATH, false, name);
        return session == null ? null : session.getTerminalSession();
    }

    public static boolean matchesHost(TermuxSession session, SshHost host) {
        return SshCommandBuilder.connectScript(host).equals(sessionScript(session));
    }

    public static boolean matchesRemoteSession(TermuxSession session, SshHost host, RemoteMuxSession remote) {
        return RemoteMuxClient.attachScript(host, remote).equals(sessionScript(session));
    }

    public static SshHost sessionHost(Context context, TermuxSession session) {
        if (sessionScript(session) == null) return null;
        return findSessionHost(session, SshHostStore.load(context));
    }

    public static SshHost findSessionHost(TermuxSession session, List<SshHost> hosts) {
        String script = sessionScript(session);
        if (script == null) return null;
        for (SshHost host : hosts) {
            if (SshCommandBuilder.connectScript(host).equals(script)
                || script.startsWith(RemoteMuxClient.attachPrefix(host))) return host;
        }
        for (SshHost host : hosts) {
            String remoteName = SshCommandBuilder.connectedSession(host, script);
            if (remoteName != null) return host.withSession(remoteName);
        }
        return null;
    }

    /** Remote multiplexer session a plain connect script attaches to, or null (TMX-83). */
    public static String remoteSessionName(TermuxSession session, SshHost host) {
        return SshCommandBuilder.connectedSession(host, sessionScript(session));
    }

    /** Recognize saved SSH sessions even if the profile was edited or removed. */
    public static boolean isManagedSshSession(TermuxSession session) {
        return isManagedSshScript(sessionScript(session));
    }

    static boolean isManagedSshScript(String script) {
        return script != null && (script.startsWith("# termux-mux ")
            || (script.startsWith(SshCommandBuilder.ENSURE_SSH)
                && script.contains("[ssh] connection lost, reconnecting")));
    }

    public static String sessionScript(TermuxSession session) {
        if (session == null) return null;
        String[] args = session.getExecutionCommand().arguments;
        return BASH.equals(session.getExecutionCommand().executable) && args != null
            && args.length == 3 && "-c".equals(args[1]) ? args[2] : null;
    }

    /** Keep a recent launch target valid when the saved host's display name changes. */
    public static String hostKey(SshHost host) {
        return SshHostCodec.encode(Collections.singletonList(new SshHost("", host.user, host.host,
            host.port, host.identityFile, host.sessionName)));
    }

    public static boolean runInNewSession(Context context, String sessionName, String script) {
        if (!new java.io.File(BASH).canExecute()) {
            // TMX-110: fresh install, bootstrap not extracted yet. Let TermuxActivity install it first.
            context.startActivity(new Intent(context, com.termux.app.TermuxActivity.class)
                .setAction(ACTION_RUN_SSH)
                .putExtra(com.termux.app.activities.SshHostsActivity.EXTRA_SESSION_NAME, sessionName)
                .putExtra(com.termux.app.activities.SshHostsActivity.EXTRA_SESSION_SCRIPT, script)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        }
        return runInNewSession(context, sessionName, script, null, null, null, false);
    }

    /** Intent action asking TermuxActivity to run an SSH script after the bootstrap is ready. */
    public static final String ACTION_RUN_SSH = "com.termux.app.ssh.RUN_SSH";

    public static boolean runTransfer(Context context, String script, PendingIntent result,
                                      String transferId, String detail, boolean upload) {
        return runInNewSession(context, context.getString(com.termux.R.string.files_transfer),
            script, result, transferId, detail, upload);
    }

    private static boolean runInNewSession(Context context, String sessionName, String script,
                                           PendingIntent result, String transferId, String detail,
                                           boolean upload) {
        Uri uri = new Uri.Builder().scheme(TERMUX_SERVICE.URI_SCHEME_SERVICE_EXECUTE)
            .path(BASH).build();
        Intent intent = new Intent(TERMUX_SERVICE.ACTION_SERVICE_EXECUTE, uri);
        intent.setClass(context, TermuxService.class);
        intent.putExtra(TERMUX_SERVICE.EXTRA_ARGUMENTS, new String[]{"-c", script});
        intent.putExtra(TERMUX_SERVICE.EXTRA_WORKDIR, TermuxConstants.TERMUX_HOME_DIR_PATH);
        intent.putExtra(TERMUX_SERVICE.EXTRA_SHELL_NAME, sessionName);
        intent.putExtra(TERMUX_SERVICE.EXTRA_COMMAND_LABEL, sessionName);
        if (result != null) intent.putExtra(TERMUX_SERVICE.EXTRA_PENDING_INTENT, result);
        if (transferId != null) {
            intent.putExtra(ScpTransfer.EXTRA_ID, transferId);
            intent.putExtra(ScpTransfer.EXTRA_DETAIL, detail);
            intent.putExtra(ScpTransfer.EXTRA_UPLOAD, upload);
        }
        intent.putExtra(TERMUX_SERVICE.EXTRA_SESSION_ACTION,
            String.valueOf(TERMUX_SERVICE.VALUE_EXTRA_SESSION_ACTION_SWITCH_TO_NEW_SESSION_AND_OPEN_ACTIVITY));
        return startSessionService(context, intent);
    }

    public static boolean startSessionService(Context context, Intent intent) {
        try {
            if (context.startService(intent) != null) return true;
        } catch (IllegalStateException | SecurityException e) {
            Logger.logStackTraceWithMessage("SshLauncher", "Failed to start terminal session", e);
        }
        Logger.showToast(context, context.getString(com.termux.R.string.error_termux_service_start_failed_general), true);
        return false;
    }
}
