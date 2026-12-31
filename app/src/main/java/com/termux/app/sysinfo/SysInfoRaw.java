package com.termux.app.sysinfo;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** TMX-109: one snapshot of the remote probe, the plain `key=value` lines before `end=1`. */
final class SysInfoRaw {
    static final String END = "end=1";

    final Map<String, String> values = new HashMap<>();
    final List<String> top = new ArrayList<>();

    /** Unknown or malformed lines are ignored so a newer or older probe never breaks the parser. */
    static SysInfoRaw parse(List<String> lines) {
        SysInfoRaw raw = new SysInfoRaw();
        for (String line : lines) {
            int eq = line.indexOf('=');
            if (eq <= 0) continue;
            String key = line.substring(0, eq).trim();
            String value = line.substring(eq + 1).trim();
            if (value.isEmpty()) continue;
            if (key.equals("top")) raw.top.add(value);
            else raw.values.put(key, value);
        }
        return raw;
    }

    String text(String key) { return values.get(key); }

    /** @return the number, or null when absent or not numeric. */
    Double number(String key) {
        String value = values.get(key);
        if (value == null) return null;
        try {
            double number = Double.parseDouble(value);
            return Double.isNaN(number) || Double.isInfinite(number) ? null : number;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
