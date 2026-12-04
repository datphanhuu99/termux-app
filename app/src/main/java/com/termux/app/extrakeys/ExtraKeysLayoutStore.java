package com.termux.app.extrakeys;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import org.json.JSONArray;

import java.util.List;

/** Persists the in-app extra keys layout. When set, it overrides "extra-keys" from termux.properties. */
public final class ExtraKeysLayoutStore {

    private static final String PREFS = "termux_extra_keys_layout";
    private static final String KEY_LAYOUT = "layout";
    private static final String KEY_LAYOUT_JSON = "layout_json";

    private ExtraKeysLayoutStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Read the current JSON format, falling back to a lossless conversion of the T-025 layout. */
    @Nullable
    public static String getEncoded(Context context) {
        SharedPreferences preferences = prefs(context);
        String json = preferences.getString(KEY_LAYOUT_JSON, null);
        if (json != null) return json;
        List<List<String>> legacy = ExtraKeysLayout.decode(preferences.getString(KEY_LAYOUT, null));
        return legacy == null ? null : ExtraKeysLayout.toExtraKeysJson(ExtraKeysLayout.ensureMenuKey(legacy));
    }

    public static boolean save(Context context, JSONArray rows) {
        return prefs(context).edit().putString(KEY_LAYOUT_JSON, rows.toString()).remove(KEY_LAYOUT).commit();
    }

    public static boolean reset(Context context) {
        return prefs(context).edit().remove(KEY_LAYOUT_JSON).remove(KEY_LAYOUT).commit();
    }
}
