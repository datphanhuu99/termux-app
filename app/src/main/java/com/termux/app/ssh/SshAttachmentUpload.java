package com.termux.app.ssh;

import android.content.Context;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static com.termux.app.ssh.SshCommandBuilder.shellQuote;

public final class SshAttachmentUpload {
    private static final String PATH_MARKER = "TERMUX_ATTACHMENT_PATH=";
    private static final String PROGRESS_MARKER = "TERMUX_ATTACHMENT_BYTES=";

    public interface ProgressListener {
        void onProgress(int percent);
    }

    private SshAttachmentUpload() {}

    public static String upload(Context context, SshHost host, File source, ProgressListener progress)
        throws IOException, InterruptedException {
        String filename = source.getName();
        if (!filename.matches("[A-Za-z0-9._-]+")) throw new IOException("Invalid staged filename");
        String name = UUID.randomUUID() + "-" + filename;
        String ipv6 = host.host.indexOf(':') >= 0 && !host.host.startsWith("[")
            ? "[" + host.host + "]" : host.host;
        String target = host.user + "@" + host.host;
        String scpTarget = host.user + "@" + ipv6;
        String options = " -o BatchMode=yes -o StrictHostKeyChecking=yes "
            + SshCommandBuilder.sharedConnectionOptions(host);
        String ssh = "ssh -T " + SshCommandBuilder.sshOptions(host) + options + " " + shellQuote(target) + " ";
        String scp = "scp " + SshCommandBuilder.scpOptions(host) + options + " "
            + shellQuote(source.getAbsolutePath()) + " ";
        String partial = "\"$HOME/attachments/." + name + ".part\"";
        String finished = "\"$HOME/attachments/" + name + "\"";
        // Poll the partial file because scp suppresses its meter when launched without a PTY.
        String stat = "stat -c %s " + partial + " 2>/dev/null || stat -f %z " + partial;
        String script = "set -e\n"
            + "timeout -k 2 20 " + ssh + shellQuote("umask 077; mkdir -p \"$HOME/attachments\"") + "\n"
            + "trap " + shellQuote("timeout -k 2 10 " + ssh + shellQuote("rm -f " + partial)
                + " >/dev/null 2>&1 || true") + " EXIT\n"
            + scp + shellQuote(scpTarget + ":attachments/." + name + ".part") + " &\n"
            + "upload=$!\n"
            + "(while sleep 1 && kill -0 \"$upload\" 2>/dev/null; do\n"
            + "  bytes=$(timeout -k 1 3 " + ssh + shellQuote(stat) + " 2>/dev/null) || continue\n"
            + "  printf '\\n" + PROGRESS_MARKER + "%s\\n' \"$bytes\"\n"
            + "done) &\n"
            + "monitor=$!\n"
            + "status=0; wait \"$upload\" || status=$?\n"
            + "kill \"$monitor\" 2>/dev/null || true\n"
            + "[ \"$status\" -eq 0 ] || exit \"$status\"\n"
            + "timeout -k 2 20 " + ssh + shellQuote("mv " + partial + " " + finished
                + " && printf '\\n" + PATH_MARKER + "%s\\n' " + finished) + "\n"
            + "trap - EXIT\n";
        ProcessBuilder builder = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", script);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        builder.redirectErrorStream(true);
        long size = source.length();
        Process process = builder.start();
        String pathLine = "";
        int lastPercent = -1;
        try (BufferedReader output = new BufferedReader(new InputStreamReader(
            process.getInputStream(), StandardCharsets.UTF_8))) {
            process.getOutputStream().close();
            String line;
            while ((line = output.readLine()) != null) {
                if (line.startsWith(PATH_MARKER)) {
                    pathLine = line.substring(PATH_MARKER.length());
                } else if (line.startsWith(PROGRESS_MARKER)) {
                    int percent = uploadPercent(line.substring(PROGRESS_MARKER.length()), size);
                    if (percent > lastPercent) {
                        progress.onProgress(percent);
                        lastPercent = percent;
                    }
                }
            }
            if (process.waitFor() != 0) throw new IOException("SCP upload failed");
            return validatePath(pathLine, name);
        } finally {
            process.destroy();
        }
    }

    static int uploadPercent(String output, long size) {
        if (size <= 0) return -1;
        try {
            long bytes = Long.parseLong(output);
            return bytes < 0 ? -1 : (int) Math.min(100, bytes * 100.0 / size);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    static String validatePath(String path, String name) throws IOException {
        if (path.startsWith("/") && path.endsWith("/attachments/" + name)) return path;
        throw new IOException("Missing remote attachment path");
    }
}
