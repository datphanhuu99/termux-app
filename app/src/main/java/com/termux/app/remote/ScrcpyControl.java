package com.termux.app.remote;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/** Big-endian control messages for the bundled scrcpy server v3.3.4. */
final class ScrcpyControl {
    static final long MOUSE = -1;
    private static final int CLIPBOARD_MAX_BYTES = (1 << 18) - 14;

    private ScrcpyControl() {}

    static byte[] key(int action, int keyCode, int repeat, int modifiers) {
        return message(14, 0).put((byte) action).putInt(keyCode).putInt(repeat).putInt(modifiers).array();
    }

    static byte[] touch(int action, long pointer, RemoteCoordinates.Position position,
                        float pressure, int actionButton, int buttons) {
        ByteBuffer bytes = message(32, 2).put((byte) action).putLong(pointer);
        putPosition(bytes, position);
        int fixedPressure = (int) (Math.max(0, Math.min(1, pressure)) * 65536);
        return bytes.putShort((short) Math.min(65535, fixedPressure))
            .putInt(actionButton).putInt(buttons).array();
    }

    static byte[] scroll(RemoteCoordinates.Position position, float horizontal, float vertical, int buttons) {
        ByteBuffer bytes = message(21, 3);
        putPosition(bytes, position);
        return bytes.putShort(scrollFixed(horizontal)).putShort(scrollFixed(vertical)).putInt(buttons).array();
    }

    static byte[] back(int action) {
        return new byte[] {4, (byte) action};
    }

    static byte[] paste(String text) {
        byte[] utf8 = text.getBytes(StandardCharsets.UTF_8);
        if (utf8.length > CLIPBOARD_MAX_BYTES) throw new IllegalArgumentException("Clipboard text too large");
        return message(14 + utf8.length, 9).putLong(0).put((byte) 1).putInt(utf8.length).put(utf8).array();
    }

    static byte[] power(boolean on) {
        return new byte[] {10, (byte) (on ? 1 : 0)};
    }

    static byte[] rotate() {
        return new byte[] {11};
    }

    private static ByteBuffer message(int size, int type) {
        return ByteBuffer.allocate(size).put((byte) type);
    }

    private static void putPosition(ByteBuffer bytes, RemoteCoordinates.Position position) {
        bytes.putInt(position.x).putInt(position.y).putShort((short) position.width).putShort((short) position.height);
    }

    private static short scrollFixed(float amount) {
        return (short) Math.max(-32768, Math.min(32767, (int) (amount * 2048)));
    }
}
