package com.termux.app;

import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;

/** Recent text copied by Termux, kept only for the lifetime of the app process. */
final class RecentClipboard {
    private static final int LIMIT = 10;
    private final LinkedList<String> entries = new LinkedList<>();

    void record(String text) {
        if (text == null || text.isEmpty()) return;

        entries.remove(text);
        entries.addFirst(text);
        if (entries.size() > LIMIT) entries.removeLast();
    }

    List<String> snapshot() {
        return new ArrayList<>(entries);
    }
}
