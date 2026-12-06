package com.termux.app.remote;

import android.content.Context;

import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

final class AdbClient {
    private static final File BINARY = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "adb");
    private final Context context;

    AdbClient(Context context) {
        this.context = context.getApplicationContext();
    }

    boolean installed() {
        return BINARY.canExecute();
    }

    Result run(String... args) throws IOException, InterruptedException {
        return runWithInput("", 12, args);
    }

    Result pair(String address, String code) throws IOException, InterruptedException {
        // adb pair accepts the code over stdin. Keep it out of process arguments and storage.
        return runWithInput(code + "\n", 12, "pair", address);
    }

    Result runWithTimeout(int seconds, String... args) throws IOException, InterruptedException {
        return runWithInput("", seconds, args);
    }

    Process start(String... args) throws IOException {
        List<String> command = new ArrayList<>();
        command.add(BINARY.getAbsolutePath());
        Collections.addAll(command, args);
        ProcessBuilder builder = new ProcessBuilder(command).redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(context, false));
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));

        return builder.start();
    }

    private Result runWithInput(String input, int seconds, String... args) throws IOException, InterruptedException {
        Process process = start(args);
        FutureTask<Result> read = new FutureTask<>(() -> {
            try (OutputStream stdin = process.getOutputStream()) {
                stdin.write(input.getBytes(StandardCharsets.UTF_8));
            }
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            try (InputStream stdout = process.getInputStream()) {
                byte[] buffer = new byte[4096];
                int count;
                while ((count = stdout.read(buffer)) != -1) {
                    if (output.size() + count > 64 * 1024) throw new IOException("ADB output too large");
                    output.write(buffer, 0, count);
                }
            }
            return new Result(process.waitFor(), output.toString("UTF-8").trim());
        });
        Thread reader = new Thread(read, "RemoteAndroidAdbOutput");
        reader.setDaemon(true);
        reader.start();
        try {
            return read.get(seconds, TimeUnit.SECONDS);
        } catch (TimeoutException e) {
            throw new IOException("ADB command timed out", e);
        } catch (ExecutionException e) {
            throw new IOException("Could not read ADB result", e.getCause());
        } finally {
            process.destroy();
            read.cancel(true);
        }
    }

    static final class Result {
        final int exitCode;
        final String output;

        Result(int exitCode, String output) {
            this.exitCode = exitCode;
            this.output = output;
        }
    }
}
