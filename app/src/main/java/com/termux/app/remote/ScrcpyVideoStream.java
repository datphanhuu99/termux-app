package com.termux.app.remote;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;

/** scrcpy 3.3.4 framing, with the forward dummy byte and without device metadata. */
final class ScrcpyVideoStream {
    private static final int H264 = 0x68323634;
    private static final long CONFIG = 1L << 63;
    private static final long KEY_FRAME = 1L << 62;
    static final int MAX_PACKET_SIZE = 8 * 1024 * 1024;

    private final DataInputStream input;
    final int width;
    final int height;

    ScrcpyVideoStream(InputStream source) throws IOException {
        input = new DataInputStream(source);
        if (input.readUnsignedByte() != 0 || input.readInt() != H264) {
            throw new IOException("Invalid scrcpy H.264 header");
        }
        width = input.readInt();
        height = input.readInt();
        if (width < 1 || height < 1 || width > 4096 || height > 4096) {
            throw new IOException("Invalid video dimensions");
        }
    }

    Packet readPacket() throws IOException {
        long flagsAndPts = input.readLong();
        int size = input.readInt();
        if (size <= 0 || size > MAX_PACKET_SIZE) throw new IOException("Invalid video packet size");
        byte[] data = new byte[size];
        input.readFully(data);
        return new Packet(flagsAndPts, data);
    }

    static final class Packet {
        final boolean config;
        final boolean keyFrame;
        final long ptsUs;
        final byte[] data;

        Packet(long flagsAndPts, byte[] data) {
            config = (flagsAndPts & CONFIG) != 0;
            keyFrame = (flagsAndPts & KEY_FRAME) != 0;
            ptsUs = flagsAndPts & ~(CONFIG | KEY_FRAME);
            this.data = data;
        }
    }
}
