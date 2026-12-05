package com.termux.app.crash;

import android.content.Context;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.util.concurrent.atomic.AtomicBoolean;

/** Retains fatal Java exceptions alongside the existing Termux crash notification workflow. */
public final class CrashReporter implements Thread.UncaughtExceptionHandler {
    private static final String TAG = "TermuxCrashReporter";
    private static volatile String activity = "Application startup";
    private static volatile String action = "None";
    private final AtomicBoolean recording = new AtomicBoolean();
    private final CrashLogStore store;
    private final Thread.UncaughtExceptionHandler previous;

    CrashReporter(CrashLogStore store, Thread.UncaughtExceptionHandler previous) {
        this.store = store;
        this.previous = previous;
    }

    public static synchronized void install(Context context) {
        Thread.UncaughtExceptionHandler previous = Thread.getDefaultUncaughtExceptionHandler();
        if (!(previous instanceof CrashReporter)) {
            Thread.setDefaultUncaughtExceptionHandler(new CrashReporter(store(context), previous));
        }
    }

    static CrashLogStore store(Context context) {
        return new CrashLogStore(new File(context.getFilesDir(), ".termux/crash"));
    }

    public static void activity(String name, String state) {
        activity = name + " (" + state + ")";
    }

    /** Pass fixed action labels only. */
    public static void action(String label) {
        action = label;
    }

    public static void logSlowMainThreadWork(String label, long started) {
        long elapsed = SystemClock.elapsedRealtime() - started;
        if (elapsed >= 250 && Looper.myLooper() == Looper.getMainLooper()) {
            Log.w(TAG, label + " blocked the main thread for " + elapsed + " ms");
        }
    }

    @Override
    public void uncaughtException(Thread thread, Throwable error) {
        boolean ownsRecording = recording.compareAndSet(false, true);
        try {
            if (ownsRecording) {
                store.write(System.currentTimeMillis(), thread,
                    "Recent activity: " + activity + "\nRecent action: " + action, error);
            }
        } catch (Throwable failure) {
            Log.e(TAG, "Could not archive crash log", failure);
        } finally {
            try {
                if (previous != null) previous.uncaughtException(thread, error);
            } finally {
                if (ownsRecording) recording.set(false);
            }
        }
    }
}
