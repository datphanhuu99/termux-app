package com.termux.app.ssh;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;

import androidx.annotation.NonNull;

import com.termux.shared.logger.Logger;
import com.termux.shared.termux.TermuxConstants;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * TMX-104: saves battery for saved-host SSH sessions while the app is not in use.
 *
 * Hidden: writes the pause marker so {@link SshCommandBuilder#connectScript} stops reconnecting, and
 * after {@link #IDLE_DISCONNECT_MS} in the background terminates their ssh clients (the remote
 * amux/tmux session keeps running). Visible again: removes the marker and wakes every waiting
 * script through its FIFO so it reconnects at once, without any polling while it waits.
 */
public final class SshIdleController {

    private static final String LOG_TAG = "SshIdleController";

    /** Directory shared with the connect script ({@code $PREFIX/tmp/dterm-ssh}). */
    static final String STATE_DIR_NAME = "dterm-ssh";
    static final String PAUSED_FILE = "paused";
    static final String PID_SUFFIX = ".pid";
    static final String WAKE_SUFFIX = ".wake";

    /** Background time before live ssh connections are closed. */
    static final long IDLE_DISCONNECT_MS = 5 * 60 * 1000L;
    /**
     * Handler delays use uptime, which stops in deep sleep; re-check wall-clock elapsed time a few
     * times instead so the disconnect happens on the first wake after the idle period.
     */
    private static final long CHECK_INTERVAL_MS = 60 * 1000L;

    private final File mDir;
    private final Handler mHandler = new Handler(Looper.getMainLooper());
    private final Runnable mCheck = this::checkIdle;
    private long mHiddenAt;

    public SshIdleController() {
        this(new File(TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH, STATE_DIR_NAME));
    }

    SshIdleController(@NonNull File dir) {
        mDir = dir;
    }

    public void onAppVisible() {
        mHandler.removeCallbacks(mCheck);
        mHiddenAt = 0;
        //noinspection ResultOfMethodCallIgnored
        new File(mDir, PAUSED_FILE).delete();
        File[] fifos = mDir.listFiles((d, name) -> name.endsWith(WAKE_SUFFIX));
        if (fifos != null) for (File fifo : fifos) wake(fifo);
    }

    public void onAppHidden() {
        try {
            //noinspection ResultOfMethodCallIgnored
            mDir.mkdirs();
            //noinspection ResultOfMethodCallIgnored
            new File(mDir, PAUSED_FILE).createNewFile();
        } catch (IOException e) {
            Logger.logDebug(LOG_TAG, "Cannot write pause marker: " + e.getMessage());
        }
        mHiddenAt = SystemClock.elapsedRealtime();
        mHandler.removeCallbacks(mCheck);
        mHandler.postDelayed(mCheck, CHECK_INTERVAL_MS);
    }

    private void checkIdle() {
        if (mHiddenAt == 0) return;
        if (SystemClock.elapsedRealtime() - mHiddenAt < IDLE_DISCONNECT_MS) {
            mHandler.postDelayed(mCheck, CHECK_INTERVAL_MS);
            return;
        }
        mHiddenAt = 0;
        disconnectAll();
    }

    /** SIGTERM the ssh client of every connect script; the scripts then wait for {@link #onAppVisible}. */
    void disconnectAll() {
        File[] pids = mDir.listFiles((d, name) -> name.endsWith(PID_SUFFIX));
        if (pids == null) return;
        File[] procs = new File("/proc").listFiles((d, name) -> name.matches("\\d+"));
        if (procs == null) return;
        for (File file : pids) {
            int script = readPid(file);
            if (script <= 0) continue;
            for (File proc : procs) {
                // Only an ssh child of a live connect script: a stale pid file never matches.
                if (parentPid(proc) == script && isSsh(proc)) {
                    android.os.Process.sendSignal(Integer.parseInt(proc.getName()), OsConstants.SIGTERM);
                }
            }
        }
    }

    /** Field 4 of /proc/<pid>/stat; the comm field (2) is in parentheses and may contain spaces. */
    static int parentPid(String stat) {
        int end = stat.lastIndexOf(')');
        if (end < 0) return -1;
        String[] fields = stat.substring(end + 1).trim().split(" ");
        try {
            return fields.length > 1 ? Integer.parseInt(fields[1]) : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int parentPid(File proc) {
        String stat = readSmall(new File(proc, "stat"));
        return stat == null ? -1 : parentPid(stat);
    }

    private static boolean isSsh(File proc) {
        String cmdline = readSmall(new File(proc, "cmdline"));
        return cmdline != null && isSshArgv0(cmdline.split("\0", 2)[0]);
    }

    static boolean isSshArgv0(String argv0) {
        return argv0.equals("ssh") || argv0.endsWith("/ssh");
    }

    private static String readSmall(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[512];
            int n = in.read(buf);
            return n <= 0 ? null : new String(buf, 0, n, StandardCharsets.UTF_8);
        } catch (IOException e) {
            return null;
        }
    }

    static int readPid(File file) {
        try (FileInputStream in = new FileInputStream(file)) {
            byte[] buf = new byte[16];
            int n = in.read(buf);
            if (n <= 0) return -1;
            return Integer.parseInt(new String(buf, 0, n, StandardCharsets.US_ASCII).trim());
        } catch (IOException | NumberFormatException e) {
            return -1;
        }
    }

    /** Non-blocking write: fails with ENXIO when no script is waiting on the FIFO, which is fine. */
    private static void wake(File fifo) {
        FileDescriptor fd = null;
        try {
            fd = Os.open(fifo.getAbsolutePath(), OsConstants.O_WRONLY | OsConstants.O_NONBLOCK, 0);
            Os.write(fd, new byte[]{'\n'}, 0, 1);
        } catch (ErrnoException | java.io.InterruptedIOException ignored) {
        } finally {
            if (fd != null) try { Os.close(fd); } catch (ErrnoException ignored) {}
        }
    }
}
