package com.termux.app.files;

import android.content.Context;
import android.content.SharedPreferences;

/** TMX-89: remembered sort mode and hidden-file toggle of the file browser. */
final class BrowserPrefs {
    private static final String PREFS = "file_browser_view";
    private static final String KEY_SORT = "sort_mode";
    private static final String KEY_SHOW_HIDDEN = "show_hidden";

    private final SharedPreferences prefs;

    BrowserPrefs(Context context) {
        prefs = context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    int sortMode() {
        int mode = prefs.getInt(KEY_SORT, FileCommands.SORT_NAME);
        return mode >= FileCommands.SORT_NAME && mode <= FileCommands.SORT_TIME ? mode : FileCommands.SORT_NAME;
    }

    void setSortMode(int mode) { prefs.edit().putInt(KEY_SORT, mode).apply(); }

    boolean showHidden() { return prefs.getBoolean(KEY_SHOW_HIDDEN, true); }

    void setShowHidden(boolean show) { prefs.edit().putBoolean(KEY_SHOW_HIDDEN, show).apply(); }
}
