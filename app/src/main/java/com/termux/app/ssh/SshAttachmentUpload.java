package com.termux.app.ssh;

import android.content.Context;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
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
        return validatePath(runUpload(context, source, uploadScript(host, source.getAbsolutePath(), name), progress), name);
    }

    static String runUpload(Context context, File source, String script, ProgressListener progress)
        throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", script);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        builder.redirectErrorStream(true);
        long size = source.length();
        Process process = builder.start();
        String pathLine = "";
        int lastPercent = -1;
        ArrayDeque<String> diagnostics = new ArrayDeque<>(4);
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
                } else if (!line.trim().isEmpty()) {
                    String printable = line.replaceAll("\\p{Cntrl}", " ").trim();
                    if (!printable.isEmpty()) {
                        if (diagnostics.size() == 4) diagnostics.removeFirst();
                        diagnostics.addLast(printable.substring(0, Math.min(printable.length(), 300)));
                    }
                }
            }
            int status = process.waitFor();
            if (status != 0) {
                throw new IOException(diagnostics.isEmpty() ? "SSH transfer exited with status " + status
                    : android.text.TextUtils.join("\n", diagnostics));
            }
            if (!pathLine.startsWith("/")) throw new IOException("Missing remote upload path");
            return pathLine;
        } finally {
            process.destroy();
        }
    }

    static String uploadScript(SshHost host, String source, String name) {
        String ssh = "ssh -T " + SshCommandBuilder.sshOptions(host)
            + " -o BatchMode=yes -o StrictHostKeyChecking=yes"
            + SshCommandBuilder.sharedConnectionOptions(host) + " "
            + shellQuote(SshCommandBuilder.sshTarget(host)) + " ";
        String scp = SshCommandBuilder.scpUploadCommand(host, false)
            + " -o BatchMode=yes -o StrictHostKeyChecking=yes -- " + shellQuote(source) + " ";
        String partial = "\"$HOME/attachments/." + name + ".part\"";
        String finished = "\"$HOME/attachments/" + name + "\"";
        // Poll the partial file because scp suppresses its meter when launched without a PTY.
        String stat = "stat -c %s " + partial + " 2>/dev/null || stat -f %z " + partial;
        return "set -e\n"
            + "remote_dir=$(timeout -k 2 20 " + ssh
            + shellQuote("umask 077; mkdir -p \"$HOME/attachments\" && cd \"$HOME/attachments\" && pwd -P") + ")\n"
            + "case \"$remote_dir\" in\n"
            + "  *[[:cntrl:]]*) echo 'Invalid remote attachment directory' >&2; exit 1;;\n"
            + "  /*) ;;\n"
            + "  *) echo 'Could not resolve remote attachment directory' >&2; exit 1;;\n"
            + "esac\n"
            + "trap " + shellQuote("timeout -k 2 10 " + ssh + shellQuote("rm -f " + partial)
                + " >/dev/null 2>&1 || true") + " EXIT\n"
            + scp + shellQuote(SshCommandBuilder.scpTargetPrefix(host))
            + "\"${remote_dir%/}/." + name + ".part\" &\n"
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
