package com.termux.app.extrakeys;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import java.util.List;

/** Persists the in-app extra keys layout. When set, it overrides "extra-keys" from termux.properties. */
public final class ExtraKeysLayoutStore {

    private static final String PREFS = "termux_extra_keys_layout";
    private static final String KEY_LAYOUT = "layout";

    private ExtraKeysLayoutStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Raw encoded layout or null when not customised. */
    @Nullable
    public static String getEncoded(Context context) {
        return prefs(context).getString(KEY_LAYOUT, null);
    }

    @Nullable
    public static List<List<String>> load(Context context) {
        return ExtraKeysLayout.decode(getEncoded(context));
    }

    public static void save(Context context, List<List<String>> rows) {
        prefs(context).edit().putString(KEY_LAYOUT, ExtraKeysLayout.encode(ExtraKeysLayout.ensureMenuKey(rows))).commit();
    }

    public static void reset(Context context) {
        prefs(context).edit().remove(KEY_LAYOUT).commit();
    }
}
