package com.termux.app.files;

import android.content.Context;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/** Runs a shell script either locally (Termux bash) or on a remote host (subclass wraps it in ssh). */
public class FileBackend {
    public static final class Result {
        public final int exit;
        public final String out;
        public Result(int exit, String out) { this.exit = exit; this.out = out; }
        public boolean ok() { return exit == 0; }
    }

    protected final Context context;

    public FileBackend(Context context) { this.context = context.getApplicationContext(); }

    public boolean isRemote() { return false; }

    public String label() { return "Local"; }

    /** Key that identifies the machine; copy/move inside the same key use cp/mv directly. */
    public String key() { return "local"; }

    /** Local command line to execute for a script on this backend. */
    protected List<String> command(String script) {
        return java.util.Arrays.asList(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c", script);
    }

    private static final int MAX_OUTPUT_BYTES = 2 * 1024 * 1024;

    public Result run(String script) throws IOException, InterruptedException {
        ProcessBuilder builder = new ProcessBuilder(command(script));
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        builder.redirectErrorStream(false);
        return readProcess(builder.start());
    }

    static Result readProcess(Process process) throws IOException, InterruptedException {
        try (InputStream stdout = process.getInputStream(); InputStream stderr = process.getErrorStream()) {
            try {
                process.getOutputStream().close();
                FutureTask<String> errors = new FutureTask<>(() -> readOutput(stderr, false));
                new Thread(errors, "TermuxFilesStderr").start();
                String out = readOutput(stdout, true);
                int exit = process.waitFor();
                String err = errors.get();
                return new Result(exit, exit == 0 ? out : (err.isEmpty() ? out : err));
            } finally {
                // Stop the writer before closing a pipe the stderr worker may still be reading.
                process.destroy();
            }
        } catch (ExecutionException e) {
            throw new IOException("Could not read file command output", e.getCause());
        }
    }

    private static String readOutput(InputStream in, boolean rejectOverflow) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[16 * 1024];
        int n;
        while ((n = in.read(chunk)) != -1) {
            int available = MAX_OUTPUT_BYTES - buffer.size();
            if (rejectOverflow && n > available) throw new IOException("File command output too large");
            buffer.write(chunk, 0, Math.min(n, available));
        }
        return new String(buffer.toByteArray(), StandardCharsets.UTF_8);
    }
}
