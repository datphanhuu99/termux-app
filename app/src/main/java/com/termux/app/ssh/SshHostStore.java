package com.termux.app.ssh;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.List;

/** Persists saved SSH hosts in app-private SharedPreferences (no secrets are stored). */
public final class SshHostStore {

    private static final String PREFS = "termux_ssh_hosts";
    private static final String KEY_HOSTS = "hosts";

    private SshHostStore() {}

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    public static List<SshHost> load(Context c) {
        return SshHostCodec.decode(prefs(c).getString(KEY_HOSTS, ""));
    }

    public static void save(Context c, List<SshHost> hosts) {
        prefs(c).edit().putString(KEY_HOSTS, SshHostCodec.encode(hosts)).commit();
    }
}
