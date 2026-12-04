package com.termux.app.home;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;

/** Stores launch targets and display names without saving terminal contents. */
public final class RecentSessions {
    private static final int LIMIT = 10;
    private static final String KEY_RECENT = "recent_sessions";
    public static final String KEY_SKIP_HOME = "skip_home";

    private RecentSessions() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("termux_home", Context.MODE_PRIVATE);
    }

    public static List<Entry> load(Context context) {
        List<Entry> entries = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(preferences(context).getString(KEY_RECENT, "[]"));
            for (int i = 0; i < saved.length() && entries.size() < LIMIT; i++) {
                JSONArray item = saved.optJSONArray(i);
                if (item != null && !item.optString(0).isEmpty()) {
                    entries.add(new Entry(item.optString(0), item.optString(1), item.optString(2),
                        item.optBoolean(3)));
                }
            }
        } catch (JSONException ignored) {
            // Treat unreadable history as empty.
        }
        return entries;
    }

    public static void record(Context context, Entry entry) {
        List<Entry> entries = load(context);
        remember(entries, entry);
        save(context, entries);
    }

    public static void renameLocalSession(Context context, String handle, String name) {
        List<Entry> entries = load(context);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.handle.equals(handle) && entry.hostKey.isEmpty()) {
                entries.set(i, new Entry(handle, name, entry.hostKey, entry.failsafe));
                save(context, entries);
                return;
            }
        }
    }

    private static void save(Context context, List<Entry> entries) {
        JSONArray saved = new JSONArray();
        for (Entry item : entries) {
            saved.put(new JSONArray().put(item.handle).put(item.name).put(item.hostKey).put(item.failsafe));
        }
        preferences(context).edit().putString(KEY_RECENT, saved.toString()).apply();
    }

    static void remember(List<Entry> entries, Entry entry) {
        for (int i = entries.size() - 1; i >= 0; i--) {
            if (entry.handle.equals(entries.get(i).handle)) entries.remove(i);
        }
        entries.add(0, entry);
        if (entries.size() > LIMIT) entries.subList(LIMIT, entries.size()).clear();
    }

    public static final class Entry {
        public final String handle;
        public final String name;
        public final String hostKey;
        public final boolean failsafe;

        public Entry(String handle, String name, String hostKey, boolean failsafe) {
            this.handle = handle;
            this.name = name;
            this.hostKey = hostKey;
            this.failsafe = failsafe;
        }
    }
}
