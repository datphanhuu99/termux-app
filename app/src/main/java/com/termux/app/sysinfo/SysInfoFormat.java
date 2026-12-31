package com.termux.app.sysinfo;

import java.util.Locale;

/** TMX-109: number formatting for the sheet; every null becomes the dash. */
final class SysInfoFormat {
    static final String DASH = "—";

    private SysInfoFormat() {}

    static String percent(Double value) {
        return value == null ? DASH : String.format(Locale.US, "%.0f%%", value);
    }

    static String degrees(Double value) {
        return value == null ? DASH : String.format(Locale.US, "%.0f°C", value);
    }

    static String rpm(Double value) {
        return value == null ? DASH : String.format(Locale.US, "%.0f RPM", value);
    }

    static String kilobytes(Double kb) {
        if (kb == null) return DASH;
        double gb = kb / (1024.0 * 1024.0);
        if (gb >= 1) return String.format(Locale.US, "%.1f GB", gb);
        return String.format(Locale.US, "%.0f MB", kb / 1024.0);
    }

    static String megabytesPerSecond(Double bytesPerSecond) {
        return bytesPerSecond == null ? DASH : String.format(Locale.US, "%.1f MB/s", bytesPerSecond / 1048576.0);
    }

    static String text(String value) {
        return value == null || value.isEmpty() ? DASH : value;
    }
}
