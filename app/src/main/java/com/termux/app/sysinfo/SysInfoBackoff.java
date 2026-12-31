package com.termux.app.sysinfo;

/** TMX-109: reconnect delay that doubles from 10 s up to 5 min and resets after a good snapshot. */
final class SysInfoBackoff {
    static final long MIN_MS = 10_000;
    static final long MAX_MS = 300_000;
    private long next = MIN_MS;

    /** Delay to wait now; the following call waits twice as long (capped). */
    long nextDelayMs() {
        long delay = next;
        next = Math.min(MAX_MS, next * 2);
        return delay;
    }

    void reset() { next = MIN_MS; }
}
