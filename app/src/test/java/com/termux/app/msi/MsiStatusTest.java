package com.termux.app.msi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;

@RunWith(RobolectricTestRunner.class)
public class MsiStatusTest {
    @Test public void parsesFullStatus() {
        MsiStatus s = MsiStatus.parse("{\"ok\":true,\"mode\":\"advanced\",\"cpu_temp\":55,\"gpu_temp\":48,"
            + "\"cpu_rpm\":2800,\"gpu_rpm\":2500,\"battery_threshold\":80,\"battery_capacity\":67,"
            + "\"profiles\":[\"quiet\",\"turbo\"],\"profile\":\"quiet\"}\n");
        assertTrue(s.ok);
        assertEquals("advanced", s.mode);
        assertEquals(55, s.cpuTemp);
        assertEquals(2500, s.gpuRpm);
        assertEquals(80, s.batteryThreshold);
        assertEquals(67, s.batteryCapacity);
        assertEquals(2, s.profiles.size());
        assertEquals("quiet", s.profile);
    }

    @Test public void nullCapacityAndProfile() {
        MsiStatus s = MsiStatus.parse("{\"ok\":true,\"mode\":\"auto\",\"battery_capacity\":null,\"profile\":null}");
        assertEquals(-1, s.batteryCapacity);
        assertNull(s.profile);
        assertTrue(s.profiles.isEmpty());
    }

    @Test public void errorReply() {
        MsiStatus s = MsiStatus.parse("{\"ok\":false,\"error\":\"bad\",\"hint\":\"try x\"}");
        assertFalse(s.ok);
        assertEquals("bad", s.error);
        assertEquals("try x", s.hint);
    }

    @Test public void garbageBecomesFailure() {
        assertFalse(MsiStatus.parse("oops").ok);
        assertEquals("empty output", MsiStatus.parse("").error);
    }

    @Test public void classifiesSetupProblems() {
        assertEquals(MsiClient.ERR_SUDO, MsiClient.classify(1, "sudo: a password is required").error);
        assertEquals(MsiClient.ERR_MISSING, MsiClient.classify(127, "bash: msi-dc: command not found").error);
        assertTrue(MsiClient.classify(0, "{\"ok\":true}").ok);
    }
}
