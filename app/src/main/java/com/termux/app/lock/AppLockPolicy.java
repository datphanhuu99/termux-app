package com.termux.app.lock;

/** Pure timing rules for the optional app lock (unit-testable). */
public final class AppLockPolicy {
    /** Timeout choices in minutes; -1 = off, 0 = immediately. */
    public static final int[] TIMEOUTS = {-1, 0, 1, 5, 15};

    private AppLockPolicy() {}

    public static boolean shouldLock(int timeoutMinutes, long hiddenAtMs, long nowMs, boolean unlockedOnce) {
        if (timeoutMinutes < 0) return false;
        if (!unlockedOnce) return true;
        if (hiddenAtMs <= 0) return false;
        return nowMs - hiddenAtMs >= timeoutMinutes * 60_000L;
    }

    public static int indexOf(int timeoutMinutes) {
        for (int i = 0; i < TIMEOUTS.length; i++) if (TIMEOUTS[i] == timeoutMinutes) return i;
        return 0;
    }
}
