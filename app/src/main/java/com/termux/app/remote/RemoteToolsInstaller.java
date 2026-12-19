package com.termux.app.remote;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;
import com.termux.shared.termux.shell.command.environment.TermuxShellEnvironment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Makes Remote Android work out of the box: once the bootstrap exists, silently installs the
 * android-tools package (adb) in the background and keeps the bundled remote-android script in
 * $PREFIX/bin. Failures (no network, apt lock) are retried on a later app start.
 */
public final class RemoteToolsInstaller {
    private static final String LOG_TAG = "RemoteToolsInstaller";
    private static final String PREFS = "remote_tools_installer";
    private static final String KEY_LAST_ATTEMPT = "last_attempt";
    private static final long RETRY_MS = TimeUnit.HOURS.toMillis(6);
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private RemoteToolsInstaller() {}

    /** True while the background install is running (UI can say "installing..." instead of offering it). */
    public static boolean isRunning() {
        return RUNNING.get();
    }

    public static void ensure(Context context) {
        final Context app = context.getApplicationContext();
        if (!new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "bash").canExecute()) return; // no bootstrap yet
        if (!RUNNING.compareAndSet(false, true)) return;
        Thread thread = new Thread(() -> {
            try {
                installScript(app);
                if (!new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "adb").canExecute()) installAdb(app);
            } catch (Throwable t) {
                Logger.logStackTraceWithMessage(LOG_TAG, "Remote tools install failed", t);
            } finally {
                RUNNING.set(false);
            }
        }, "RemoteToolsInstaller");
        thread.setDaemon(true);
        thread.start();
    }

    private static void installAdb(Context app) throws IOException, InterruptedException {
        SharedPreferences prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        long now = System.currentTimeMillis();
        if (now - prefs.getLong(KEY_LAST_ATTEMPT, 0) < RETRY_MS) return;
        prefs.edit().putLong(KEY_LAST_ATTEMPT, now).apply();

        File log = new File(TermuxConstants.TERMUX_HOME_DIR_PATH, ".termux/remote-tools-install.log");
        //noinspection ResultOfMethodCallIgnored
        log.getParentFile().mkdirs();
        ProcessBuilder builder = new ProcessBuilder(Arrays.asList(
            TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH + "/bash", "-c",
            // Redirect in the shell: ProcessBuilder.redirectOutput(File) needs API 26.
            "exec >\"$INSTALL_LOG\" 2>&1; "
                + "o='-o Dpkg::Options::=--force-confold'; pkg install -y $o android-tools; "
                // Termux does not support partial upgrades: a fresh adb may need newer libs
                // (e.g. libc++). Upgrade its dependencies, then everything, until adb runs.
                + "adb version >/dev/null 2>&1 && exit 0; "
                + "apt-get install -y $o --only-upgrade $(apt-cache depends android-tools | awk '/Depends:/{print $2}'); "
                + "adb version >/dev/null 2>&1 && exit 0; "
                + "pkg upgrade -y $o; adb version"))
            .redirectErrorStream(true);
        builder.environment().clear();
        builder.environment().putAll(new TermuxShellEnvironment().getEnvironment(app, false));
        builder.environment().put("DEBIAN_FRONTEND", "noninteractive");
        builder.environment().put("INSTALL_LOG", log.getAbsolutePath());
        builder.directory(new File(TermuxConstants.TERMUX_HOME_DIR_PATH));
        Process process = builder.start();
        process.getOutputStream().close();
        if (!waitFor(process, TimeUnit.MINUTES.toMillis(10))) {
            process.destroy();
            Logger.logError(LOG_TAG, "android-tools install timed out");
            return;
        }
        Logger.logInfo(LOG_TAG, "android-tools install exit " + process.exitValue() + ", log: " + log);
    }

    /** Process.waitFor(long, TimeUnit) needs API 26; poll instead. */
    private static boolean waitFor(Process process, long timeoutMs) throws InterruptedException {
        long deadline = System.currentTimeMillis() + timeoutMs;
        while (true) {
            try {
                process.exitValue();
                return true;
            } catch (IllegalThreadStateException running) {
                if (System.currentTimeMillis() >= deadline) return false;
                Thread.sleep(500);
            }
        }
    }

    private static void installScript(Context app) throws IOException {
        byte[] bundled;
        try (InputStream in = app.getAssets().open("remote-android")) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            bundled = out.toByteArray();
        }
        File target = new File(TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH, "remote-android");
        if (target.isFile() && target.length() == bundled.length && Arrays.equals(readAll(target), bundled)) return;
        File tmp = new File(target.getPath() + ".tmp");
        try (OutputStream out = new FileOutputStream(tmp)) {
            out.write(bundled);
        }
        //noinspection ResultOfMethodCallIgnored
        tmp.setExecutable(true, true);
        if (!tmp.renameTo(target)) throw new IOException("Cannot install " + target);
    }

    private static byte[] readAll(File file) throws IOException {
        try (InputStream in = new java.io.FileInputStream(file)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int n;
            while ((n = in.read(buffer)) != -1) out.write(buffer, 0, n);
            return out.toByteArray();
        }
    }
}
