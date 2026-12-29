package com.termux.app.extrakeys;

import com.termux.R;
import com.termux.shared.termux.extrakeys.ExtraKeyButton;

import org.json.JSONObject;

/** What the editor shows for a key: a short text or, for toolbar actions, an icon. */
public final class ExtraKeyLabels {

    public static final int KEY = 0;
    public static final int COMBO = 1;
    public static final int TEXT = 2;
    public static final String[] ACTION_FIELDS = {
        ExtraKeyButton.KEY_KEY_NAME, ExtraKeyButton.KEY_MACRO, ExtraKeyButton.KEY_TEXT
    };

    private ExtraKeyLabels() {}

    public static int type(JSONObject config) {
        if (config.has(ExtraKeyButton.KEY_MACRO)) return COMBO;
        if (config.has(ExtraKeyButton.KEY_TEXT)) return TEXT;
        return KEY;
    }

    /** Full text of a key, used for titles and tests. */
    public static String text(Object key) {
        if (!(key instanceof JSONObject)) return key.toString();
        JSONObject config = (JSONObject) key;
        return config.optString(ExtraKeyButton.KEY_DISPLAY_NAME, config.optString(ACTION_FIELDS[type(config)]));
    }

    /** Name of the toolbar action behind a key (icon-only keys), or null. */
    private static String actionName(Object key) {
        if (key instanceof JSONObject) {
            JSONObject config = (JSONObject) key;
            if (config.has(ExtraKeyButton.KEY_DISPLAY_NAME) || type(config) != KEY) return null;
            return config.optString(ExtraKeyButton.KEY_KEY_NAME);
        }
        return key.toString();
    }

    /** Icon for a toolbar action key, 0 when the key is shown as text. */
    public static int icon(Object key) {
        String name = actionName(key);
        if (name == null) return 0;
        switch (name) {
            case ExtraKeysLayout.ATTACH_KEY: return R.drawable.ic_terminal_attachment;
            case ExtraKeysLayout.GESTURE_KEY: return R.drawable.ic_terminal_navigation_gestures;
            case ExtraKeysLayout.KEEP_SCREEN_KEY: return R.drawable.ic_keep_screen_on;
            case ExtraKeysLayout.TABS_KEY: return R.drawable.ic_terminal_tabs;
            case "KEYBOARD": return R.drawable.ic_terminal_keyboard;
            default: return 0;
        }
    }

    /** Readable name for a toolbar action key name, 0 for ordinary keys. */
    public static int name(Object key) {
        String name = actionName(key);
        if (name == null) return 0;
        switch (name) {
            case ExtraKeysLayout.ATTACH_KEY: return R.string.extra_key_attach;
            case ExtraKeysLayout.GESTURE_KEY: return R.string.extra_key_gesture;
            case ExtraKeysLayout.KEEP_SCREEN_KEY: return R.string.extra_key_keep_screen;
            case ExtraKeysLayout.TABS_KEY: return R.string.extra_key_tabs;
            case "KEYBOARD": return R.string.extra_key_keyboard;
            default: return 0;
        }
    }

    /** Short cell text: empty for icon keys, arrows as symbols. */
    public static String cellText(Object key) {
        if (icon(key) != 0) return "";
        String text = text(key);
        switch (text) {
            case "UP": return "↑";
            case "DOWN": return "↓";
            case "LEFT": return "←";
            case "RIGHT": return "→";
            default: return text;
        }
    }
}
