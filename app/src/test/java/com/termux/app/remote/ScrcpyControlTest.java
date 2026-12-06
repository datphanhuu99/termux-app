package com.termux.app.remote;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

public class ScrcpyControlTest {
    private final RemoteCoordinates.Position position = new RemoteCoordinates.Position(10, 20, 1080, 1920);

    @Test
    public void serializesKeyAndTouch() {
        assertBytes("00 01 0000001d 00000002 00001001", ScrcpyControl.key(1, 29, 2, 4097));
        assertBytes("02 00 0000000000000003 0000000a 00000014 0438 0780 8000 00000000 00000000",
            ScrcpyControl.touch(0, 3, position, .5f, 0, 0));
        assertBytes("02 00 ffffffffffffffff 0000000a 00000014 0438 0780 ffff 00000002 00000002",
            ScrcpyControl.touch(0, ScrcpyControl.MOUSE, position, 1, 2, 2));
    }

    @Test
    public void serializesScrollAndCommands() {
        assertBytes("03 0000000a 00000014 0438 0780 0800 f800 00000001",
            ScrcpyControl.scroll(position, 1, -1, 1));
        assertBytes("03 0000000a 00000014 0438 0780 7fff 8000 00000000",
            ScrcpyControl.scroll(position, 32, -32, 0));
        assertBytes("04 00", ScrcpyControl.back(0));
        assertBytes("04 01", ScrcpyControl.back(1));
        assertBytes("0a 00", ScrcpyControl.power(false));
        assertBytes("0a 01", ScrcpyControl.power(true));
        assertBytes("0b", ScrcpyControl.rotate());
    }

    @Test
    public void serializesUnicodeClipboardAndPaste() {
        assertBytes("09 0000000000000000 01 00000006 5669e1bb8774", ScrcpyControl.paste("Việt"));
    }

    @Test(expected = IllegalArgumentException.class)
    public void rejectsOversizedClipboard() {
        ScrcpyControl.paste(new String(new char[1 << 18]));
    }

    @Test
    public void mapsScaledSurfaceAndClampsExistingGesture() {
        RemoteCoordinates.Position mapped = RemoteCoordinates.map(125.9f, 249.9f, 250, 500, 500, 1000, false);
        assertEquals(251, mapped.x);
        assertEquals(499, mapped.y);
        assertEquals(500, mapped.width);
        assertEquals(1000, mapped.height);
        assertNull(RemoteCoordinates.map(250, 300, 250, 500, 500, 1000, false));
        mapped = RemoteCoordinates.map(-1, 500, 250, 500, 500, 1000, true);
        assertEquals(0, mapped.x);
        assertEquals(999, mapped.y);
        mapped = RemoteCoordinates.map(400, 100, 500, 250, 1000, 500, false);
        assertEquals(800, mapped.x);
        assertEquals(200, mapped.y);
        assertNull(RemoteCoordinates.map(0, 0, 0, 250, 1000, 500, true));
    }

    private static void assertBytes(String hex, byte[] actual) {
        String compact = hex.replace(" ", "");
        byte[] expected = new byte[compact.length() / 2];
        for (int i = 0; i < expected.length; i++) {
            expected[i] = (byte) Integer.parseInt(compact.substring(2 * i, 2 * i + 2), 16);
        }
        assertArrayEquals(expected, actual);
    }
}
