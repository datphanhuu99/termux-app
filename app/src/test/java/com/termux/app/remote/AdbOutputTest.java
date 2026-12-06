package com.termux.app.remote;

import org.junit.Test;

import static org.junit.Assert.*;

public class AdbOutputTest {
    @Test
    public void validatesAndNormalizesEndpoints() {
        assertEquals("mi5.local:5555", AdbOutput.endpoint(" Mi5.LOCAL:05555 "));
        assertEquals("10.42.0.200:5555", AdbOutput.endpoint("10.42.0.200:5555"));
        assertEquals("[fd7a::1]:5555", AdbOutput.endpoint("[FD7A::1]:5555"));
        for (String invalid : new String[]{"--help:5555", "a;id:5555", "a:0", "a:65536",
            "a", "fd7a::1:5555", "[:::]:5", "999.0.0.1:5555", "a:5\nextra", "a:+5"}) {
            assertNull(invalid, AdbOutput.endpoint(invalid));
        }
    }

    @Test
    public void parsesOnlyTheSelectedTransport() {
        String devices = "* daemon started successfully\nList of devices attached\r\n"
            + "usb123\tdevice\r\nmi5:5555\tunauthorized\r\nother:5555\toffline\n"
            + "nomatch:5555\tdevice product:phone\n";
        assertEquals(AdbOutput.State.UNAUTHORIZED, AdbOutput.devices(devices).get("mi5:5555"));
        assertEquals(AdbOutput.State.OFFLINE, AdbOutput.devices(devices).get("other:5555"));
        assertEquals(AdbOutput.State.CONNECTED, AdbOutput.devices(devices).get("nomatch:5555"));
        assertNull(AdbOutput.devices(devices).get("match:5555"));
    }

    @Test
    public void parsesGetStateAndAuthorizationErrors() {
        assertEquals(AdbOutput.State.CONNECTED, AdbOutput.state("* daemon started successfully\ndevice\n"));
        assertEquals(AdbOutput.State.UNAUTHORIZED, AdbOutput.state("error: device unauthorized.\nSee adb help"));
        assertEquals(AdbOutput.State.OFFLINE, AdbOutput.state("adb: error: device offline"));
        assertEquals(AdbOutput.State.DISCONNECTED, AdbOutput.state("error: device 'foo' not found"));
        assertEquals(AdbOutput.State.DISCONNECTED, AdbOutput.state("already connected to foo:5555"));
    }

    @Test
    public void requiresExplicitPairingSuccess() {
        assertTrue(AdbOutput.paired("Enter pairing code: Successfully paired to 10.0.0.1:4444 [guid=adb-x]"));
        assertFalse(AdbOutput.paired("Failed: Wrong password or connection dropped"));
    }
}
