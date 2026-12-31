package com.termux.app.sysinfo;

import android.content.Context;
import android.content.SharedPreferences;

import com.termux.app.ssh.SshHost;

import java.util.HashSet;
import java.util.Set;

/** TMX-109: remembered button position and the machines whose button is hidden. */
final class SysInfoPrefs {
    private static final String PREFS = "sysinfo_button";
    private static final String KEY_RIGHT = "edge_right";
    private static final String KEY_Y = "y_fraction";
    private static final String KEY_HIDDEN = "hidden_hosts";
    private static final float DEFAULT_Y = 0.35f;

    private final SharedPreferences prefs;

    SysInfoPrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static String hostKey(SshHost host) {
        return host.user + "@" + host.host + ":" + host.port;
    }

    boolean onRightEdge() { return prefs.getBoolean(KEY_RIGHT, true); }

    float yFraction() {
        float y = prefs.getFloat(KEY_Y, DEFAULT_Y);
        return y < 0f || y > 1f ? DEFAULT_Y : y;
    }

    void setPosition(boolean right, float yFraction) {
        prefs.edit().putBoolean(KEY_RIGHT, right).putFloat(KEY_Y, Math.max(0f, Math.min(1f, yFraction))).apply();
    }

    boolean isHidden(SshHost host) {
        return prefs.getStringSet(KEY_HIDDEN, new HashSet<>()).contains(hostKey(host));
    }

    void setHidden(SshHost host, boolean hidden) {
        Set<String> set = new HashSet<>(prefs.getStringSet(KEY_HIDDEN, new HashSet<>()));
        if (hidden) set.add(hostKey(host)); else set.remove(hostKey(host));
        prefs.edit().putStringSet(KEY_HIDDEN, set).apply();
    }
}
