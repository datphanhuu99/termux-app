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

    /** No new bytes or output for this long means scp/ssh is hung (dead link behind a stale ControlMaster). */
    static final long STALL_MILLIS = 120_000;

    /** Thrown when the user cancelled the transfer. */
    public static final class CancelledException extends IOException {
        public CancelledException() { super("Cancelled"); }
    }

    /** Thrown when the transfer made no progress for {@link #STALL_MILLIS}. */
    public static final class StalledException extends IOException {
        public StalledException() { super("Stalled"); }
    }

    /** Shared flag + process handle so another thread can stop a running transfer. */
    public static final class Cancellation {
        private volatile boolean cancelled;
        private volatile Process process;

        public void cancel() {
            cancelled = true;
            Process running = process;
            if (running != null) stop(running);
        }

        public boolean isCancelled() { return cancelled; }

        void attach(Process started) {
            process = started;
            if (cancelled) stop(started);
        }
    }

    private static void stop(Process process) {
        process.destroy();
        new Thread(() -> {
            try {
                if (!process.waitFor(3, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly();
            } catch (InterruptedException e) {
                process.destroyForcibly();
            }
        }, "TermuxAttachmentKill").start();
        try {
            process.getInputStream().close();
        } catch (IOException ignored) {
            // Closing only unblocks the reader.
        }
    }

    public static String upload(Context context, SshHost host, File source, ProgressListener progress,
                                Cancellation cancellation) throws IOException, InterruptedException {
        String filename = source.getName();
        if (!filename.matches("[A-Za-z0-9._-]+")) throw new IOException("Invalid staged filename");
        String name = UUID.randomUUID() + "-" + filename;
        return validatePath(runUpload(context, source, uploadScript(host, source.getAbsolutePath(), name),
            progress, cancellation), name);
    }

    /** Shared-file uploads (no cancel button): same watchdog, never cancelled. */
    static String runUpload(Context context, File source, String script, ProgressListener progress)
        throws IOException, InterruptedException {
        return runUpload(context, source, script, progress, new Cancellation());
    }

    static String runUpload(Context context, File source, String script, ProgressListener progress,
                            Cancellation cancellation) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", script);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        return run(builder, source.length(), progress, cancellation, STALL_MILLIS);
    }

    static String run(ProcessBuilder builder, long size, ProgressListener progress,
                      Cancellation cancellation, long stallMillis) throws IOException, InterruptedException {
        builder.redirectErrorStream(true);
        if (cancellation.isCancelled()) throw new CancelledException();
        Process process = builder.start();
        cancellation.attach(process);
        java.util.concurrent.atomic.AtomicLong lastActivity =
            new java.util.concurrent.atomic.AtomicLong(System.nanoTime());
        java.util.concurrent.atomic.AtomicBoolean stalled = new java.util.concurrent.atomic.AtomicBoolean();
        Thread watchdog = new Thread(() -> {
            try {
                while (process.isAlive()) {
                    Thread.sleep(Math.min(500, Math.max(10, stallMillis / 4)));
                    if ((System.nanoTime() - lastActivity.get()) / 1_000_000 > stallMillis) {
                        stalled.set(true);
                        stop(process);
                        return;
                    }
                }
            } catch (InterruptedException ignored) {
                // Transfer finished.
            }
        }, "TermuxAttachmentWatchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        String[] pathLine = {""};
        ArrayDeque<String> diagnostics = new ArrayDeque<>(4);
        // Read on a side thread: a leftover scp/ssh child can keep the pipe open after bash is gone.
        Thread reader = new Thread(() -> {
            int lastPercent = -1;
            String lastBytes = "";
            try (BufferedReader output = new BufferedReader(new InputStreamReader(
                process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = output.readLine()) != null) {
                    if (line.startsWith(PATH_MARKER)) {
                        synchronized (diagnostics) { pathLine[0] = line.substring(PATH_MARKER.length()); }
                        lastActivity.set(System.nanoTime());
                    } else if (line.startsWith(PROGRESS_MARKER)) {
                        String bytes = line.substring(PROGRESS_MARKER.length());
                        if (!bytes.equals(lastBytes)) {
                            lastBytes = bytes;
                            lastActivity.set(System.nanoTime());
                        }
                        int percent = uploadPercent(bytes, size);
                        if (percent > lastPercent) {
                            progress.onProgress(percent);
                            lastPercent = percent;
                        }
                    } else if (!line.trim().isEmpty()) {
                        lastActivity.set(System.nanoTime());
                        String printable = line.replaceAll("\\p{Cntrl}", " ").trim();
                        if (!printable.isEmpty()) {
                            synchronized (diagnostics) {
                                if (diagnostics.size() == 4) diagnostics.removeFirst();
                                diagnostics.addLast(printable.substring(0, Math.min(printable.length(), 300)));
                            }
                        }
                    }
                }
            } catch (IOException ignored) {
                // Stream closed because the transfer was stopped.
            }
        }, "TermuxAttachmentReader");
        reader.setDaemon(true);
        reader.start();
        try {
            process.getOutputStream().close();
            int status = process.waitFor();
            reader.join(2000);
            if (cancellation.isCancelled()) throw new CancelledException();
            if (stalled.get()) throw new StalledException();
            synchronized (diagnostics) {
                if (status != 0) {
                    throw new IOException(diagnostics.isEmpty() ? "SSH transfer exited with status " + status
                        : String.join("\n", diagnostics));
                }
                if (!pathLine[0].startsWith("/")) throw new IOException("Missing remote upload path");
                return pathLine[0];
            }
        } finally {
            watchdog.interrupt();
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
            + "trap 'kill \"$upload\" \"$monitor\" 2>/dev/null || true; exit 143' TERM\n"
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
