package com.termux.app.sysinfo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** TMX-109: derived machine info shown on the floating button and the sheet. Null = unknown ("—"). */
public final class SysInfo {
    public static final int TEMP_WARN = 70;
    public static final int TEMP_HOT = 85;
    /** QKit status older than this is ignored (QK-24 writes it about every second). */
    static final long QKIT_MAX_AGE_SECONDS = 10;

    public enum Level { NONE, OK, WARN, HOT }

    public Double cpuPercent;
    public String load;
    public Double cpuTemp;
    public Double gpuTemp;
    public Double cpuRpm;
    public Double gpuRpm;
    public String powerMode;
    public String battery;
    public String cooler;
    public Double ramUsedKb;
    public Double ramTotalKb;
    public Double diskUsedKb;
    public Double diskTotalKb;
    public Double diskReadBps;
    public Double diskWriteBps;
    public Double netRxBps;
    public Double netTxBps;
    public List<String> top = Collections.emptyList();
    public boolean fromQkit;
    /** QKit status exists but is too old, so /proc and /sys were used. */
    public boolean qkitStale;

    private SysInfo() {}

    static SysInfo empty() { return new SysInfo(); }

    /** False when the probe returned nothing usable (macOS, busybox): the host is unsupported. */
    public boolean hasData() {
        return cpuPercent != null || load != null || cpuTemp != null || gpuTemp != null || ramTotalKb != null
            || diskTotalKb != null || diskReadBps != null || netRxBps != null || !top.isEmpty() || fromQkit;
    }

    public Level level() {
        if (cpuTemp == null) return Level.NONE;
        if (cpuTemp >= TEMP_HOT) return Level.HOT;
        return cpuTemp >= TEMP_WARN ? Level.WARN : Level.OK;
    }

    /** @param previous the snapshot before {@code current}, or null for the first one (no rates yet). */
    static SysInfo of(SysInfoRaw current, SysInfoRaw previous) {
        SysInfo info = new SysInfo();
        info.load = current.text("load");
        info.top = new ArrayList<>(current.top);
        info.cpuTemp = current.number("cpu_temp");
        Double total = current.number("mem_total");
        Double avail = current.number("mem_avail");
        info.ramTotalKb = total;
        if (total != null && avail != null) info.ramUsedKb = Math.max(0, total - avail);
        info.diskTotalKb = current.number("disk_total");
        info.diskUsedKb = current.number("disk_used");
        if (previous != null) addRates(info, current, previous);
        addQkit(info, current);
        return info;
    }

    private static void addRates(SysInfo info, SysInfoRaw cur, SysInfoRaw prev) {
        Double dtMs = delta(cur, prev, "t_ms");
        Double dTotal = delta(cur, prev, "cpu_total");
        Double dIdle = delta(cur, prev, "cpu_idle");
        if (dTotal != null && dIdle != null && dTotal > 0) {
            info.cpuPercent = clamp((dTotal - dIdle) * 100.0 / dTotal);
        }
        if (dtMs == null || dtMs <= 0) return;
        double seconds = dtMs / 1000.0;
        info.diskReadBps = rate(delta(cur, prev, "disk_rd"), 512, seconds);
        info.diskWriteBps = rate(delta(cur, prev, "disk_wr"), 512, seconds);
        info.netRxBps = rate(delta(cur, prev, "net_rx"), 1, seconds);
        info.netTxBps = rate(delta(cur, prev, "net_tx"), 1, seconds);
    }

    /** QKit wins over /sys when its status is fresh; a missing field still falls back. */
    private static void addQkit(SysInfo info, SysInfoRaw cur) {
        Double ts = cur.number("qk_ts");
        Double now = cur.number("now");
        if (ts == null || now == null) return;
        double seconds = ts > 1e11 ? ts / 1000.0 : ts;
        if (Math.abs(now - seconds) >= QKIT_MAX_AGE_SECONDS) {
            info.qkitStale = true;
            return;
        }
        info.fromQkit = true;
        Double cpu = cur.number("qk_cpu_temp");
        if (cpu != null) info.cpuTemp = cpu;
        info.gpuTemp = cur.number("qk_gpu_temp");
        info.cpuRpm = cur.number("qk_cpu_rpm");
        info.gpuRpm = cur.number("qk_gpu_rpm");
        info.powerMode = cur.text("qk_power_mode");
        info.battery = cur.text("qk_battery");
        info.cooler = cur.text("qk_cooler");
    }

    private static Double delta(SysInfoRaw cur, SysInfoRaw prev, String key) {
        Double a = cur.number(key);
        Double b = prev.number(key);
        if (a == null || b == null || a < b) return null;
        return a - b;
    }

    private static Double rate(Double delta, int unit, double seconds) {
        return delta == null ? null : delta * unit / seconds;
    }

    private static double clamp(double percent) {
        return Math.max(0, Math.min(100, percent));
    }
}
