package com.termux.app.msi;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Parsed reply of the remote `msi-dc` CLI (status or the result of a change command). */
public final class MsiStatus {
    public static final String[] MODES = {"auto", "basic", "advanced", "cooler"};

    public final boolean ok;
    public final String mode;
    public final int cpuTemp, gpuTemp, cpuRpm, gpuRpm;
    public final int batteryThreshold;
    /** Current battery percentage, or -1 when the laptop does not report it. */
    public final int batteryCapacity;
    public final List<String> profiles;
    /** Active profile name, or null. */
    public final String profile;
    public final String error;
    public final String hint;

    private MsiStatus(boolean ok, String mode, int cpuTemp, int gpuTemp, int cpuRpm, int gpuRpm,
                      int batteryThreshold, int batteryCapacity, List<String> profiles, String profile,
                      String error, String hint) {
        this.ok = ok;
        this.mode = mode;
        this.cpuTemp = cpuTemp;
        this.gpuTemp = gpuTemp;
        this.cpuRpm = cpuRpm;
        this.gpuRpm = gpuRpm;
        this.batteryThreshold = batteryThreshold;
        this.batteryCapacity = batteryCapacity;
        this.profiles = profiles;
        this.profile = profile;
        this.error = error;
        this.hint = hint;
    }

    public static MsiStatus failure(String error, String hint) {
        return new MsiStatus(false, "", 0, 0, 0, 0, 0, -1, Collections.emptyList(), null, error, hint);
    }

    /** Never throws: malformed output becomes a failure carrying the raw text. */
    public static MsiStatus parse(String json) {
        try {
            JSONObject o = new JSONObject(json == null ? "" : json.trim());
            if (!o.optBoolean("ok", false)) {
                return failure(o.optString("error", "unknown error"), o.optString("hint", ""));
            }
            List<String> profiles = new ArrayList<>();
            JSONArray arr = o.optJSONArray("profiles");
            for (int i = 0; arr != null && i < arr.length(); i++) profiles.add(arr.optString(i));
            return new MsiStatus(true, o.optString("mode", "auto"), o.optInt("cpu_temp"), o.optInt("gpu_temp"),
                o.optInt("cpu_rpm"), o.optInt("gpu_rpm"), o.optInt("battery_threshold", 100),
                o.isNull("battery_capacity") ? -1 : o.optInt("battery_capacity", -1), profiles,
                o.isNull("profile") ? null : o.optString("profile", null), "", "");
        } catch (JSONException e) {
            String raw = json == null ? "" : json.trim();
            return failure(raw.isEmpty() ? "empty output" : raw.substring(0, Math.min(raw.length(), 200)), "");
        }
    }
}
