package com.termux.app.home;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;

/** Stores launch targets and display names without saving terminal contents. */
public final class RecentSessions {
    private static final int LIMIT = 40; // TMX-74: per-host "ended sessions" counts must not shrink when other hosts add entries
    private static final String KEY_RECENT = "recent_sessions";
    private static final Executor WRITER = Executors.newSingleThreadExecutor();
    private static SharedPreferences recentPreferences;
    private static List<Entry> recentEntries;
    public static final String KEY_SKIP_HOME = "skip_home";

    private RecentSessions() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("termux_home", Context.MODE_PRIVATE);
    }

    public static synchronized List<Entry> load(Context context) {
        return new ArrayList<>(entries(context));
    }

    // Callers hold the class monitor. Home and rename see the latest state while a save is queued.
    private static List<Entry> entries(Context context) {
        SharedPreferences prefs = preferences(context);
        if (prefs == recentPreferences) return recentEntries;
        List<Entry> entries = new ArrayList<>();
        try {
            JSONArray saved = new JSONArray(prefs.getString(KEY_RECENT, "[]"));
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
        recentPreferences = prefs;
        recentEntries = entries;
        return entries;
    }

    public static synchronized void record(Context context, Entry entry) {
        List<Entry> entries = entries(context);
        remember(entries, entry);
        save(recentPreferences, entries);
    }

    static synchronized void clear(Context context, List<Entry> ended) {
        List<Entry> entries = entries(context);
        if (entries.removeAll(ended)) save(recentPreferences, entries);
    }

    public static synchronized void renameLocalSession(Context context, String handle, String name) {
        List<Entry> entries = entries(context);
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.handle.equals(handle) && entry.hostKey.isEmpty()) {
                entries.set(i, new Entry(handle, name, entry.hostKey, entry.failsafe));
                save(recentPreferences, entries);
                return;
            }
        }
    }

    private static void save(SharedPreferences prefs, List<Entry> entries) {
        List<Entry> snapshot = new ArrayList<>(entries);
        WRITER.execute(() -> {
            JSONArray saved = new JSONArray();
            for (Entry item : snapshot) {
                saved.put(new JSONArray().put(item.handle).put(item.name).put(item.hostKey).put(item.failsafe));
            }
            prefs.edit().putString(KEY_RECENT, saved.toString()).apply();
        });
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
