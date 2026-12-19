package com.termux.app.ssh;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.List;

/** Persists saved SSH hosts in app-private SharedPreferences (no secrets are stored). */
public final class SshHostStore {

    private static final String PREFS = "termux_ssh_hosts";
    private static final String KEY_HOSTS = "hosts";

    private static String sCachedRaw;
    private static List<SshHost> sCachedHosts;

    private SshHostStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Returns a new list; decoding is cached until the stored value changes. */
    public static synchronized List<SshHost> load(Context c) {
        String raw = prefs(c).getString(KEY_HOSTS, "");
        if (sCachedHosts == null || !raw.equals(sCachedRaw)) {
            sCachedHosts = SshHostCodec.decode(raw);
            sCachedRaw = raw;
        }
        return new ArrayList<>(sCachedHosts);
    }

    public static synchronized void save(Context c, List<SshHost> hosts) {
        String raw = SshHostCodec.encode(hosts);
        prefs(c).edit().putString(KEY_HOSTS, raw).apply();
        sCachedRaw = null;
        sCachedHosts = null;
    }
}
