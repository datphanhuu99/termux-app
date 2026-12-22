package com.termux.app.home;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

/** Home preferences; remembers the multiplexer session last chosen for each saved host (TMX-82). */
public final class RecentSessions {
    public static final String KEY_SKIP_HOME = "skip_home";
    /** Pre TMX-82 ended-session history; removed on first use. */
    private static final String KEY_LEGACY_RECENT = "recent_sessions";
    private static final String KEY_LAST_SESSION_PREFIX = "last_session:";

    private RecentSessions() {}

    public static SharedPreferences preferences(Context context) {
        return context.getSharedPreferences("termux_home", Context.MODE_PRIVATE);
    }

    /** The remote session the user picked last on this host, or null. */
    @Nullable
    public static String lastSession(Context context, String hostKey) {
        return preferences(context).getString(KEY_LAST_SESSION_PREFIX + hostKey, null);
    }

    public static void rememberSession(Context context, String hostKey, String sessionName) {
        preferences(context).edit()
            .remove(KEY_LEGACY_RECENT)
            .putString(KEY_LAST_SESSION_PREFIX + hostKey, sessionName)
            .apply();
    }
}
