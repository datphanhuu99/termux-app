package com.termux.app.remote;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.LinkedHashMap;
import java.util.Map;

final class RemoteDeviceStore {
    private final SharedPreferences preferences;

    RemoteDeviceStore(Context context) {
        preferences = context.getSharedPreferences("termux_remote_android", Context.MODE_PRIVATE);
    }

    Map<String, String> load() {
        Map<String, String> devices = new LinkedHashMap<>();
        JSONArray saved;
        try {
            saved = new JSONArray(preferences.getString("devices", "[]"));
        } catch (JSONException e) {
            return devices;
        }
        for (int i = 0; i < saved.length(); i++) {
            JSONObject item = saved.optJSONObject(i);
            if (item == null) continue;
            String endpoint = AdbOutput.endpoint(item.optString("endpoint"));
            String name = item.optString("name").trim();
            if (endpoint != null && !name.isEmpty()) devices.put(endpoint, name);
        }
        return devices;
    }

    RemoteVideoSettings videoSettings(String endpoint) {
        RemoteVideoSettings defaults = RemoteVideoSettings.DEFAULT;
        return new RemoteVideoSettings(
            preferences.getInt("video.size." + endpoint, defaults.size),
            preferences.getInt("video.bitrate." + endpoint, defaults.bitrateKbps),
            preferences.getInt("video.fps." + endpoint, defaults.fps));
    }

    void saveVideoSettings(String endpoint, RemoteVideoSettings settings) {
        preferences.edit()
            .putInt("video.size." + endpoint, settings.size)
            .putInt("video.bitrate." + endpoint, settings.bitrateKbps)
            .putInt("video.fps." + endpoint, settings.fps)
            .apply();
    }

    void deleteVideoSettings(String endpoint) {
        preferences.edit().remove("video.size." + endpoint)
            .remove("video.bitrate." + endpoint).remove("video.fps." + endpoint).apply();
    }

    void save(Map<String, String> devices) {
        JSONArray saved = new JSONArray();
        for (Map.Entry<String, String> device : devices.entrySet()) {
            JSONObject item = new JSONObject();
            try {
                item.put("endpoint", device.getKey());
                item.put("name", device.getValue());
            } catch (JSONException e) {
                throw new IllegalStateException(e);
            }
            saved.put(item);
        }
        preferences.edit().putString("devices", saved.toString()).apply();
    }
}
