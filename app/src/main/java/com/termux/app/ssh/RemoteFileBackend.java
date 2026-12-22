package com.termux.app.ssh;

import android.content.Context;

import com.termux.app.files.ConflictPlan;
import com.termux.app.files.FileBackend;
import com.termux.app.files.FileCommands;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.IOException;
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

    /** Each source gets an empty staging directory so scp cannot merge or overwrite entries. */
    public static String downloadScript(SshHost host, List<String> remotePaths, String stagingDirectory) {
        StringBuilder script = new StringBuilder("set -e\n").append(SshCommandBuilder.ENSURE_SSH);
        for (int i = 0; i < remotePaths.size(); i++) {
            String item = stagingDirectory + "/partial-" + i;
            String complete = stagingDirectory + "/complete-" + i;
            script.append("mkdir -- ").append(shellQuote(item)).append('\n')
                .append(SshCommandBuilder.downloadScript(host, remotePaths.get(i), item))
                .append("mv -T -- ").append(shellQuote(item)).append(' ').append(shellQuote(complete)).append('\n');
        }
        return script.toString();
    }

    public static String uploadSharedFile(Context context, SshHost host, File source, String destination,
                                          SshAttachmentUpload.ProgressListener progress)
        throws IOException, InterruptedException {
        String script = SshCommandBuilder.sharedUploadScript(host, source.getAbsolutePath(), source.getName(), destination);
        return SshAttachmentUpload.runUpload(context, source, script, progress);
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

    /** One scp per item so each lands on its resolved name (TMX-89: no silent overwrite). */
    public static String uploadItemsScript(SshHost host, List<ConflictPlan.Item> items, String remoteDir) {
        String dir = remoteDir.isEmpty() ? "." : remoteDir;
        StringBuilder sb = new StringBuilder("failed=0\n");
        for (ConflictPlan.Item item : items) {
            sb.append(SshCommandBuilder.scpUploadCommand(host, true)).append(" -- ").append(shellQuote(item.source))
                .append(' ').append(shellQuote(SshCommandBuilder.scpTargetPrefix(host) + FileCommands.child(dir, item.name)))
                .append(" || failed=$?\n");
        }
        return sb.append("if [ \"$failed\" = 0 ]; then\n  echo '[files] upload done'\nelse\n")
            .append("  echo \"[files] upload failed (exit $failed)\" >&2\n")
            .append("  echo 'Press Enter to close.'; read -r _\n  exit \"$failed\"\nfi\n").toString();
    }
}
