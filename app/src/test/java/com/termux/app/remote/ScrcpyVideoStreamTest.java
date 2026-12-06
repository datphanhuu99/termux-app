package com.termux.app.remote;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;

import static org.junit.Assert.*;

public class ScrcpyVideoStreamTest {
    @Test
    public void readsHeaderAndPacketFlags() throws IOException {
        ScrcpyVideoStream stream = stream(3, new byte[]{1, 2, 3});
        assertEquals(576, stream.width);
        assertEquals(1024, stream.height);
        ScrcpyVideoStream.Packet packet = stream.readPacket();
        assertTrue(packet.keyFrame);
        assertFalse(packet.config);
        assertEquals(54321, packet.ptsUs);
        assertArrayEquals(new byte[]{1, 2, 3}, packet.data);
    }

    @Test(expected = IOException.class)
    public void rejectsInvalidPacketLength() throws IOException {
        stream(-1, new byte[0]).readPacket();
    }

    @Test(expected = EOFException.class)
    public void rejectsTruncatedPacket() throws IOException {
        stream(3, new byte[]{1}).readPacket();
    }

    private ScrcpyVideoStream stream(int size, byte[] payload) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream data = new DataOutputStream(bytes)) {
            data.writeByte(0);
            data.writeInt(0x68323634); // h264
            data.writeInt(576);
            data.writeInt(1024);
            data.writeLong((1L << 62) | 54321);
            data.writeInt(size);
            data.write(payload);
        }
        return new ScrcpyVideoStream(new ByteArrayInputStream(bytes.toByteArray()));
    }
}
