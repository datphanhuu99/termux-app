package com.termux.app.sysinfo;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class SysInfoTest {
    private static SysInfoRaw raw(String... lines) {
        return SysInfoRaw.parse(Arrays.asList(lines));
    }

    private static final String[] PREV = {"t_ms=10000", "now=100", "cpu_total=1000", "cpu_idle=800",
        "net_rx=1000000", "net_tx=0", "disk_rd=0", "disk_wr=0"};

    @Test public void parserIgnoresJunkAndKeepsTop() {
        SysInfoRaw r = raw("junk", "=x", "load=0.52", "top=12.0 java", "top= 3.1 sshd", "empty=", "cpu_temp=abc");
        assertEquals("0.52", r.text("load"));
        assertEquals(2, r.top.size());
        assertNull(r.number("cpu_temp"));
        assertNull(r.text("empty"));
    }

    @Test public void fallbackWithoutQkitComputesRates() {
        SysInfoRaw cur = raw("t_ms=13000", "now=103", "cpu_total=1400", "cpu_idle=1000", "cpu_temp=62",
            "mem_total=2097152", "mem_avail=1048576", "disk_total=1000", "disk_used=400",
            "net_rx=4145728", "net_tx=3145728", "disk_rd=4096", "disk_wr=2048", "load=1.5");
        SysInfo info = SysInfo.of(cur, raw(PREV));
        assertEquals(50.0, info.cpuPercent, 0.01);
        assertEquals(62.0, info.cpuTemp, 0.01);
        assertEquals(1048576.0, info.ramUsedKb, 0.01);
        assertEquals(1048576.0, info.netRxBps, 0.01);
        assertEquals(1048576.0, info.netTxBps, 0.01);
        assertEquals(4096 * 512 / 3.0, info.diskReadBps, 0.01);
        assertNull(info.gpuTemp);
        assertNull(info.powerMode);
        assertFalse(info.fromQkit);
        assertEquals(SysInfo.Level.OK, info.level());
    }

    @Test public void firstSnapshotHasNoRatesAndMissingFieldsAreNull() {
        SysInfo info = SysInfo.of(raw("t_ms=1", "cpu_total=10", "cpu_idle=5"), null);
        assertNull(info.cpuPercent);
        assertNull(info.netRxBps);
        assertNull(info.ramUsedKb);
        assertEquals(SysInfo.Level.NONE, info.level());
    }

    @Test public void counterResetGivesNoRate() {
        SysInfo info = SysInfo.of(raw("t_ms=13000", "net_rx=5", "cpu_total=1", "cpu_idle=1"), raw(PREV));
        assertNull(info.netRxBps);
        assertNull(info.cpuPercent);
    }

    @Test public void freshQkitOverridesAndAddsFields() {
        SysInfoRaw cur = raw("now=100", "cpu_temp=40", "qk_ts=95", "qk_cpu_temp=88", "qk_gpu_temp=71",
            "qk_cpu_rpm=3200", "qk_gpu_rpm=2900", "qk_power_mode=performance", "qk_battery=87", "qk_cooler=on");
        SysInfo info = SysInfo.of(cur, null);
        assertTrue(info.fromQkit);
        assertEquals(88.0, info.cpuTemp, 0.01);
        assertEquals(71.0, info.gpuTemp, 0.01);
        assertEquals(3200.0, info.cpuRpm, 0.01);
        assertEquals("performance", info.powerMode);
        assertEquals(SysInfo.Level.HOT, info.level());
    }

    @Test public void qkitTimestampInMillisecondsIsAccepted() {
        SysInfo info = SysInfo.of(raw("now=1700000000", "qk_ts=1699999995500", "qk_gpu_temp=50"), null);
        assertEquals(50.0, info.gpuTemp, 0.01);
        SysInfo ms = SysInfo.of(raw("now=1700000000", "qk_ts=1699999900000", "qk_gpu_temp=50"), null);
        assertNull(ms.gpuTemp);
    }

    @Test public void staleQkitIsIgnoredAndFallsBack() {
        SysInfoRaw cur = raw("now=100", "cpu_temp=75", "qk_ts=80", "qk_cpu_temp=40", "qk_gpu_temp=50");
        SysInfo info = SysInfo.of(cur, null);
        assertFalse(info.fromQkit);
        assertEquals(75.0, info.cpuTemp, 0.01);
        assertNull(info.gpuTemp);
        assertEquals(SysInfo.Level.WARN, info.level());
    }

    @Test public void oldQkitWithOnlyTimestampKeepsFallbackTemperature() {
        SysInfo info = SysInfo.of(raw("now=100", "cpu_temp=55", "qk_ts=99"), null);
        assertTrue(info.fromQkit);
        assertEquals(55.0, info.cpuTemp, 0.01);
        assertNull(info.cpuRpm);
    }

    @Test public void levelBoundaries() {
        assertEquals(SysInfo.Level.OK, SysInfo.of(raw("cpu_temp=69"), null).level());
        assertEquals(SysInfo.Level.WARN, SysInfo.of(raw("cpu_temp=70"), null).level());
        assertEquals(SysInfo.Level.WARN, SysInfo.of(raw("cpu_temp=84"), null).level());
        assertEquals(SysInfo.Level.HOT, SysInfo.of(raw("cpu_temp=85"), null).level());
    }

    @Test public void formatUsesDashForMissing() {
        assertEquals("—", SysInfoFormat.percent(null));
        assertEquals("1.5 GB", SysInfoFormat.kilobytes(1.5 * 1024 * 1024));
        assertEquals("512 MB", SysInfoFormat.kilobytes(512.0 * 1024));
        assertEquals("1.0 MB/s", SysInfoFormat.megabytesPerSecond(1048576.0));
    }

    @Test public void listOverloadCompiles() {
        List<String> lines = Arrays.asList("load=1");
        assertEquals("1", SysInfoRaw.parse(lines).text("load"));
    }

    @Test public void emptyProbeIsUnsupportedButAnyFieldCounts() {
        assertFalse(SysInfo.of(raw("t_ms=1", "now=100"), null).hasData());
        assertTrue(SysInfo.of(raw("mem_total=100"), null).hasData());
        assertTrue(SysInfo.of(raw("top=1.0 java"), null).hasData());
    }

    @Test public void staleQkitIsFlagged() {
        SysInfo info = SysInfo.of(raw("now=1000", "qk_ts=100", "cpu_temp=50"), null);
        assertTrue(info.qkitStale);
        assertFalse(info.fromQkit);
    }
}
