package com.termux.app.ssh;

import android.content.Context;

import com.termux.app.files.FileBackend;
import com.termux.shared.termux.TermuxConstants;

import java.util.Arrays;
import java.util.List;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

/** Runs file scripts on a saved SSH host (key auth only, reuses the shared ControlMaster socket). */
public final class RemoteFileBackend extends FileBackend {
    private final SshHost host;

    public RemoteFileBackend(Context context, SshHost host) {
        super(context);
        this.host = host;
    }

    public SshHost host() { return host; }

    @Override public boolean isRemote() { return true; }

    @Override public String label() { return host.displayName(); }

    @Override public String key() { return SshLauncher.hostKey(host); }

    static String sshCommand(SshHost host, String script) {
        return "ssh -T -o BatchMode=yes " + SshCommandBuilder.sshOptions(host)
            + SshCommandBuilder.sharedConnectionOptions(host) + " "
            + shellQuote(SshCommandBuilder.sshTarget(host)) + " " + shellQuote(script);
    }

    @Override
    protected List<String> command(String script) {
        return Arrays.asList(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", sshCommand(host, script));
    }

    /** Interactive shell on the host starting in dir. */
    public static String shellHereScript(SshHost host, String dir) {
        return "ssh -t " + SshCommandBuilder.sshOptions(host) + SshCommandBuilder.sharedConnectionOptions(host) + " "
            + shellQuote(SshCommandBuilder.sshTarget(host)) + " "
            + shellQuote("cd -- " + shellQuote(dir) + " && exec \"${SHELL:-sh}\" -l") + "\n";
    }

    public static String downloadScript(SshHost host, List<String> remotePaths, String localDir) {
        StringBuilder sb = new StringBuilder("set -e\nmkdir -p -- " + shellQuote(localDir) + "\n");
        for (String p : remotePaths) {
            sb.append("scp -r ").append(SshCommandBuilder.scpOptions(host))
                .append(SshCommandBuilder.sharedConnectionOptions(host)).append(' ')
                .append(shellQuote(SshCommandBuilder.scpTargetPrefix(host) + p)).append(' ')
                .append(shellQuote(localDir + "/")).append('\n');
        }
        return sb.append("echo '[files] download done'\n").toString();
    }

    public static String uploadScript(SshHost host, List<String> localPaths, String remoteDir) {
        StringBuilder sb = new StringBuilder("if ").append(SshCommandBuilder.scpUploadCommand(host, true))
            .append(" --");
        for (String p : localPaths) sb.append(' ').append(shellQuote(p));
        String dir = remoteDir.isEmpty() ? "./" : remoteDir;
        if (!dir.endsWith("/")) dir += "/";
        return sb.append(' ').append(shellQuote(SshCommandBuilder.scpTargetPrefix(host) + dir))
            .append("\nthen\n  echo '[files] upload done'\nelse\n  status=$?\n")
            .append("  echo \"[files] upload failed (exit $status)\" >&2\n")
            .append("  echo 'Press Enter to close.'; read -r _\n  exit \"$status\"\nfi\n").toString();
    }
}
