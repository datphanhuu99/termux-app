package com.termux.app.extrakeys;

import android.content.Context;
import android.content.SharedPreferences;

import androidx.annotation.Nullable;

import com.termux.shared.termux.extrakeys.ExtraKeyButton;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.List;

/** Persists the in-app extra keys layout. When set, it overrides "extra-keys" from termux.properties. */
public final class ExtraKeysLayoutStore {

    private static final String PREFS = "termux_extra_keys_layout";
    private static final String KEY_LAYOUT = "layout";
    private static final String KEY_LAYOUT_JSON = "layout_json";

    private static final String KEY_TOOLBAR_ACTIONS_MIGRATED = "toolbar_actions_migrated";
    /** TMX-79: keep-screen and amux tabs moved from a fixed side column into the layout; add them once. */
    private static final String KEY_SCREEN_TABS_MIGRATED = "screen_tabs_keys_migrated";
    /** TMX-84: the gear key duplicated the terminal menu button; drop it from saved layouts once. */
    private static final String KEY_MENU_KEY_REMOVED = "menu_key_removed_migrated";

    private ExtraKeysLayoutStore() {}

    private static SharedPreferences prefs(Context context) {
        return context.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    /** Read the in-app override and upgrade layouts saved before toolbar actions were editable. */
    @Nullable
    public static String getEncoded(Context context) {
        SharedPreferences preferences = prefs(context);
        String json = preferences.getString(KEY_LAYOUT_JSON, null);
        boolean actionsMigrated = json != null && preferences.getBoolean(KEY_TOOLBAR_ACTIONS_MIGRATED, false);
        boolean screenTabsMigrated = json != null && preferences.getBoolean(KEY_SCREEN_TABS_MIGRATED, false);
        boolean menuRemoved = json != null && preferences.getBoolean(KEY_MENU_KEY_REMOVED, false);
        if (actionsMigrated && screenTabsMigrated && menuRemoved) return json;
        if (json == null) {
            List<List<String>> legacy = ExtraKeysLayout.decode(preferences.getString(KEY_LAYOUT, null));
            if (legacy == null) return null;
            json = ExtraKeysLayout.toExtraKeysJson(legacy);
        }
        try {
            JSONArray migrated = withToolbarActions(json, !actionsMigrated, !screenTabsMigrated);
            if (!menuRemoved) migrated = withoutMenuKey(migrated);
            save(context, migrated);
            return migrated.toString();
        } catch (JSONException e) {
            // The layout readers handle malformed configuration and fall back to defaults.
            return json;
        }
    }

    /** Add the toolbar actions to a properties layout while preserving its other shortcuts. */
    public static JSONArray withToolbarActions(String layout) throws JSONException {
        return withToolbarActions(layout, true, true);
    }

    static JSONArray withToolbarActions(String layout, boolean attachGesture, boolean screenTabs) throws JSONException {
        JSONArray source = new JSONArray(layout);
        JSONArray rows = new JSONArray();
        boolean hasAttach = false;
        boolean hasGesture = false;
        boolean hasKeepScreen = false;
        boolean hasTabs = false;
        for (int rowIndex = 0; rowIndex < source.length(); rowIndex++) {
            JSONArray sourceRow = source.getJSONArray(rowIndex);
            JSONArray row = new JSONArray();
            for (int keyIndex = 0; keyIndex < sourceRow.length(); keyIndex++) {
                Object entry = sourceRow.get(keyIndex);
                Object key = entry instanceof JSONObject
                    ? ((JSONObject) entry).opt(ExtraKeyButton.KEY_KEY_NAME) : entry;
                if (ExtraKeysLayout.ATTACH_KEY.equals(key)) {
                    if (hasAttach) continue;
                    hasAttach = true;
                } else if (ExtraKeysLayout.GESTURE_KEY.equals(key)) {
                    if (hasGesture) continue;
                    hasGesture = true;
                } else if (ExtraKeysLayout.KEEP_SCREEN_KEY.equals(key)) {
                    if (hasKeepScreen) continue;
                    hasKeepScreen = true;
                } else if (ExtraKeysLayout.TABS_KEY.equals(key)) {
                    if (hasTabs) continue;
                    hasTabs = true;
                }
                row.put(entry);
            }
            rows.put(row);
        }
        if (rows.length() == 0) rows.put(new JSONArray());
        int second = Math.min(1, rows.length() - 1);
        if (attachGesture && !hasAttach) rows.getJSONArray(0).put(ExtraKeysLayout.ATTACH_KEY);
        if (screenTabs && !hasKeepScreen) rows.getJSONArray(0).put(ExtraKeysLayout.KEEP_SCREEN_KEY);
        if (attachGesture && !hasGesture) rows.getJSONArray(second).put(ExtraKeysLayout.GESTURE_KEY);
        if (screenTabs && !hasTabs) rows.getJSONArray(second).put(ExtraKeysLayout.TABS_KEY);
        return rows;
    }

    /** Remove plain MENU keys (macros and custom displays stay); a row left empty is dropped. */
    static JSONArray withoutMenuKey(JSONArray source) throws JSONException {
        JSONArray rows = new JSONArray();
        for (int rowIndex = 0; rowIndex < source.length(); rowIndex++) {
            JSONArray sourceRow = source.getJSONArray(rowIndex);
            JSONArray row = new JSONArray();
            for (int keyIndex = 0; keyIndex < sourceRow.length(); keyIndex++) {
                Object entry = sourceRow.get(keyIndex);
                boolean plainMenu = ExtraKeysLayout.MENU_KEY.equals(entry) || (entry instanceof JSONObject
                    && ExtraKeysLayout.MENU_KEY.equals(((JSONObject) entry).opt(ExtraKeyButton.KEY_KEY_NAME))
                    && !((JSONObject) entry).has(ExtraKeyButton.KEY_POPUP));
                if (!plainMenu) row.put(entry);
            }
            if (row.length() > 0) rows.put(row);
        }
        if (rows.length() == 0) rows.put(new JSONArray());
        return rows;
    }

    public static boolean save(Context context, JSONArray rows) {
        return prefs(context).edit().putString(KEY_LAYOUT_JSON, rows.toString())
            .putBoolean(KEY_TOOLBAR_ACTIONS_MIGRATED, true).putBoolean(KEY_SCREEN_TABS_MIGRATED, true)
            .putBoolean(KEY_MENU_KEY_REMOVED, true).remove(KEY_LAYOUT).commit();
    }

    public static boolean reset(Context context) {
        return prefs(context).edit().remove(KEY_LAYOUT_JSON).remove(KEY_LAYOUT)
            .remove(KEY_TOOLBAR_ACTIONS_MIGRATED).remove(KEY_SCREEN_TABS_MIGRATED).remove(KEY_MENU_KEY_REMOVED).commit();
    }
}
