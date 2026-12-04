package com.termux.app.suggest;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/** Pure logic: parse shell history, find what is typed after the prompt, rank suggestions. */
public final class CommandSuggester {
    private static final String[] PROMPT_MARKERS = {"$ ", "# ", "% ", "❯ ", "➜ ", "> ", "λ "};
    private static final int MAX_HISTORY = 5000;

    /** Most recent first, unique. */
    private final List<String> recent = new ArrayList<>();
    private final Map<String, Integer> counts = new HashMap<>();

    /** Accepts zsh extended (": 1700000000:0;cmd") and plain bash history lines, oldest first. */
    public void load(String history) {
        recent.clear();
        counts.clear();
        String[] lines = history.split("\n");
        LinkedHashSet<String> seen = new LinkedHashSet<>();
        for (int i = lines.length - 1; i >= 0 && seen.size() < MAX_HISTORY; i--) {
            String cmd = clean(lines[i]);
            if (cmd == null) continue;
            counts.merge(cmd, 1, Integer::sum);
            seen.add(cmd);
        }
        recent.addAll(seen);
    }

    static String clean(String line) {
        String cmd = line;
        if (cmd.startsWith(": ")) {
            int semi = cmd.indexOf(';');
            if (semi < 0) return null;
            cmd = cmd.substring(semi + 1);
        }
        cmd = cmd.trim();
        if (cmd.isEmpty() || cmd.startsWith("#") || cmd.endsWith("\\") || cmd.length() > 300) return null;
        for (int i = 0; i < cmd.length(); i++) if (Character.isISOControl(cmd.charAt(i))) return null;
        return cmd;
    }

    /** Text typed after the last prompt marker before the cursor, or null if no prompt is visible. */
    public static String typedPrefix(String lineBeforeCursor) {
        if (lineBeforeCursor == null) return null;
        int best = -1, len = 0;
        for (String m : PROMPT_MARKERS) {
            int i = lineBeforeCursor.lastIndexOf(m);
            if (i > best) { best = i; len = m.length(); }
        }
        if (best < 0) {
            // Prompt that ends exactly at the cursor ("user@host:~$").
            String t = lineBeforeCursor.trim();
            return t.endsWith("$") || t.endsWith("%") || t.endsWith("❯") || t.endsWith("#") ? "" : null;
        }
        return lineBeforeCursor.substring(best + len).replaceAll("^\\s+", "");
    }

    /** Up to max suggestions: pinned first (if matching), then prefix matches by recency, then by frequency. */
    public List<String> suggest(String prefix, Collection<String> pinned, int max) {
        LinkedHashSet<String> out = new LinkedHashSet<>();
        String p = prefix == null ? "" : prefix;
        for (String pin : pinned) if (pin.startsWith(p) && !pin.equals(p)) out.add(pin);
        if (p.isEmpty()) {
            List<String> byCount = new ArrayList<>(recent);
            byCount.sort((a, b) -> Integer.compare(counts.getOrDefault(b, 0), counts.getOrDefault(a, 0)));
            for (String c : byCount) { if (out.size() >= max) break; out.add(c); }
        } else {
            for (String c : recent) { if (out.size() >= max) break; if (c.startsWith(p) && !c.equals(p)) out.add(c); }
        }
        List<String> list = new ArrayList<>(out);
        return list.size() > max ? list.subList(0, max) : list;
    }
}
