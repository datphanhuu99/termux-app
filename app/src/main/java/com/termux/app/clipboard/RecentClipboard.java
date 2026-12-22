package com.termux.app.clipboard;

import java.util.ArrayList;
import java.util.List;

/** Recent text copied by Termux, kept only for the lifetime of the app process. */
final class RecentClipboard {
    private static final int LIMIT = 10;
    // ArrayList + index ops on purpose: with compileSdk 36, addFirst/removeLast bind to the Java 21
    // List methods, which the desugar runtime lacks -> NoSuchMethodError crash on copy.
    private final ArrayList<String> entries = new ArrayList<>();

    /**
     * Whether a clipboard write is confirmed by reading it back. {@code readBack} is only trusted
     * when the app could read the clipboard (focused); otherwise the write is assumed to have landed.
     */
    static boolean landed(String written, CharSequence readBack, boolean canRead) {
        if (!canRead) return true;
        return readBack != null && readBack.toString().equals(written);
    }

    void record(String text) {
        if (text == null || text.isEmpty()) return;

        entries.remove(text);
        entries.add(0, text);
        if (entries.size() > LIMIT) entries.remove(entries.size() - 1);
    }

    List<String> snapshot() {
        return new ArrayList<>(entries);
    }
}
