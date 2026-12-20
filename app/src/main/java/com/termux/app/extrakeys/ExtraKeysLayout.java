package com.termux.app.extrakeys;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java model of a user-editable extra keys layout (rows of key names).
 * Stored as text: rows separated by '\n', keys separated by '\t'.
 */
public final class ExtraKeysLayout {

    public static final String ATTACH_KEY = "ATTACH";
    public static final String GESTURE_KEY = "GESTURE";
    public static final String MENU_KEY = "MENU";
    public static final String KEEP_SCREEN_KEY = "KEEPSCREEN";
    public static final String TABS_KEY = "TABS";

    public static final List<List<String>> DEFAULT_ROWS = Collections.unmodifiableList(Arrays.asList(
        Collections.unmodifiableList(Arrays.asList("ESC", "/", "-", "HOME", "UP", "END", MENU_KEY, ATTACH_KEY, KEEP_SCREEN_KEY)),
        Collections.unmodifiableList(Arrays.asList("TAB", "CTRL", "ALT", "LEFT", "DOWN", "RIGHT", "KEYBOARD", GESTURE_KEY, TABS_KEY))));

    /** Keys offered in the picker. Any other text is also accepted as a literal key. */
    public static final List<String> AVAILABLE_KEYS = Collections.unmodifiableList(Arrays.asList(
        MENU_KEY, ATTACH_KEY, GESTURE_KEY, KEEP_SCREEN_KEY, TABS_KEY, "ESC", "TAB", "CTRL", "ALT", "SHIFT", "FN",
        "UP", "DOWN", "LEFT", "RIGHT", "HOME", "END", "PGUP", "PGDN",
        "INS", "DEL", "BKSP", "ENTER", "SPACE",
        "KEYBOARD", "DRAWER", "PASTE", "SCROLL",
        "F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "F9", "F10", "F11", "F12",
        "/", "-", "|", "~", ":", "*", "$", "&", "'", "\"", "`", ";", "<", ">", "[", "]", "{", "}", "_", "=", "+", "#"));

    public static final int MAX_ROWS = 4;

    private ExtraKeysLayout() {}

    public static List<List<String>> copyOf(List<List<String>> rows) {
        List<List<String>> out = new ArrayList<>();
        if (rows != null) for (List<String> r : rows) out.add(new ArrayList<>(r));
        return out;
    }

    /** Normalise a key: trim, drop tabs/newlines. Returns null if empty. */
    public static String sanitizeKey(String key) {
        if (key == null) return null;
        String k = key.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim();
        return k.isEmpty() ? null : k;
    }

    public static String encode(List<List<String>> rows) {
        StringBuilder sb = new StringBuilder();
        boolean firstRow = true;
        for (List<String> row : rows) {
            List<String> clean = new ArrayList<>();
            for (String k : row) { String s = sanitizeKey(k); if (s != null) clean.add(s); }
            if (clean.isEmpty()) continue;
            if (!firstRow) sb.append('\n');
            firstRow = false;
            for (int i = 0; i < clean.size(); i++) {
                if (i > 0) sb.append('\t');
                sb.append(clean.get(i));
            }
        }
        return sb.toString();
    }

    /** Parse an encoded layout. Returns null if input is null/blank (meaning "not customised"). */
    public static List<List<String>> decode(String encoded) {
        if (encoded == null || encoded.trim().isEmpty()) return null;
        List<List<String>> rows = new ArrayList<>();
        for (String line : encoded.split("\n", -1)) {
            List<String> row = new ArrayList<>();
            for (String k : line.split("\t", -1)) { String s = sanitizeKey(k); if (s != null) row.add(s); }
            if (!row.isEmpty()) rows.add(row);
        }
        return rows.isEmpty() ? null : rows;
    }

    /** Make sure the MENU key exists so the user can always get back to the config menu. */
    public static List<List<String>> ensureMenuKey(List<List<String>> rows) {
        List<List<String>> out = copyOf(rows);
        for (List<String> r : out) if (r.contains(MENU_KEY)) return out;
        if (out.isEmpty()) out.add(new ArrayList<>());
        out.get(0).add(MENU_KEY);
        return out;
    }

    /** Convert to the JSON-ish format accepted by ExtraKeysInfo / termux.properties. */
    public static String toExtraKeysJson(List<List<String>> rows) {
        StringBuilder sb = new StringBuilder("[");
        boolean firstRow = true;
        for (List<String> row : rows) {
            if (row.isEmpty()) continue;
            if (!firstRow) sb.append(", ");
            firstRow = false;
            sb.append('[');
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) sb.append(", ");
                sb.append(jsonString(row.get(i)));
            }
            sb.append(']');
        }
        return sb.append(']').toString();
    }

    static String jsonString(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') sb.append('\\').append(c);
            else if (c < 0x20) sb.append(String.format("\\u%04x", (int) c));
            else sb.append(c);
        }
        return sb.append('"').toString();
    }
}
