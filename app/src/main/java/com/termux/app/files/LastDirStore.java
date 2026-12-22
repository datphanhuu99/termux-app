package com.termux.app.files;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Remembers the last directory (and scroll position) browsed per host, plus which host was browsed
 * last so plain "Files" reopens it (TMX-71, TMX-85). Host key "local" means this device.
 */
public final class LastDirStore {
    public static final String LOCAL = "local";
    private static final String PREFS = "file_browser_last_dir";
    private static final String LAST_KEY = "@last_key", LAST_HOST = "@last_host";

    /** Minimal key-value view so the logic is testable without Android. */
    public interface Kv {
        String get(String key);
        void put(String key, String value);
    }

    private final Kv kv;

    public LastDirStore(Kv kv) { this.kv = kv; }

    public static LastDirStore of(Context context) {
        SharedPreferences p = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        return new LastDirStore(new Kv() {
            @Override public String get(String key) { return p.getString(key, null); }
            @Override public void put(String key, String value) {
                if (value == null) p.edit().remove(key).apply(); else p.edit().putString(key, value).apply();
            }
        });
    }

    public String path(String hostKey) {
        String v = kv.get("dir:" + hostKey);
        return v == null || !v.startsWith("/") ? null : v;
    }

    public int scroll(String hostKey, String path) {
        String v = kv.get("pos:" + hostKey);
        if (v == null || path == null) return 0;
        int bar = v.indexOf('|');
        if (bar < 0 || !v.substring(bar + 1).equals(path)) return 0;
        try { return Math.max(0, Integer.parseInt(v.substring(0, bar))); } catch (NumberFormatException e) { return 0; }
    }

    /** @param encodedHost SshHostCodec encoding of the host, or null for this device. */
    public void remember(String hostKey, String encodedHost, String path, int scroll) {
        if (path == null || !path.startsWith("/")) return;
        kv.put("dir:" + hostKey, path);
        kv.put("pos:" + hostKey, Math.max(0, scroll) + "|" + path);
        kv.put(LAST_KEY, hostKey);
        kv.put(LAST_HOST, encodedHost);
    }

    public void forget(String hostKey) {
        kv.put("dir:" + hostKey, null);
        kv.put("pos:" + hostKey, null);
    }

    /** Key of the host browsed last, or null. */
    public String lastKey() { return kv.get(LAST_KEY); }

    /** Encoded host browsed last; null when it was this device. */
    public String lastHost() { return kv.get(LAST_HOST); }

    /**
     * Next directory to try after {@code failed} could not be listed, starting from the remembered
     * {@code remembered}: its parent first, then home (""); null when there is nothing left to try.
     */
    public static String fallback(String remembered, String failed) {
        if (failed == null || failed.isEmpty()) return null;
        if (failed.equals(remembered)) {
            String parent = FileCommands.parent(remembered);
            if (!parent.equals("/") && !parent.equals(remembered)) return parent;
        }
        return "";
    }

    /** The saved host whose key was browsed last, or null for this device / a deleted host (TMX-85). */
    public static <T> T lastHost(String lastKey, java.util.List<T> saved, java.util.function.Function<T, String> keyOf) {
        if (lastKey == null || LOCAL.equals(lastKey)) return null;
        for (T host : saved) if (lastKey.equals(keyOf.apply(host))) return host;
        return null;
    }
}
