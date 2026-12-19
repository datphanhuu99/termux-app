package com.termux.view;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class OscClipboardTest {
    private final List<String> copies = new ArrayList<>();
    private final TerminalEmulator emulator = new TerminalEmulator(new TerminalOutput() {
        @Override public void write(byte[] data, int offset, int count) {}
        @Override public void titleChanged(String oldTitle, String newTitle) {}
        @Override public void onCopyTextToClipboard(String text) { copies.add(text); }
        @Override public void onPasteTextFromClipboard() {}
        @Override public void onBell() {}
        @Override public void onColorsChanged() {}
    }, 80, 24, 10, 20, 100, null);

    @Test
    public void writesUtf8WithBelAndStringTerminator() {
        append("\033]52;c;aMOp\007");
        append("\033]52;;aGVsbG8=\033");
        append("\\");
        assertEquals(Arrays.asList("hé", "hello"), copies);
    }

    @Test
    public void ignoresQueriesAndMalformedWrites() {
        append("\033]52;c;?\007");
        append("\033]52;c;aG!!VsbG8=\007");
        append("\033]52;aGVsbG8=\007");
        assertEquals(0, copies.size());
    }

    @Test
    public void controlBytesInMalformedPayloadDoNotAffectTheTerminalOrClipboard() {
        append("A\033]52;c;aGVs\001bG8=\007B");
        assertEquals(0, copies.size());
        assertEquals("AB", emulator.getSelectedText(0, 0, 79, 0));
    }

    @Test
    public void lineBreaksInsideBase64AreIgnored() {
        append("A\033]52;c;aGVs\r\nbG8=\007B");
        assertEquals(Arrays.asList("hello"), copies);
        assertEquals("AB", emulator.getSelectedText(0, 0, 79, 0));
    }

    @Test
    public void acceptsLargeWritesAndDiscardsOversizedPayloadUntilTerminator() {
        char[] data = new char[24 * 1024];
        Arrays.fill(data, 'Y');
        append("\033]52;c;" + new String(data) + "\007");
        assertEquals(18 * 1024, copies.get(0).length());

        char[] oversized = new char[105 * 1024];
        Arrays.fill(oversized, 'A');
        append("\033]52;c;" + new String(oversized) + "\033\\visible");
        assertEquals(1, copies.size());
        assertEquals("visible", emulator.getSelectedText(0, 0, 79, 0));
    }

    @Test
    public void anEmbeddedEscapeAtTheSizeLimitDoesNotEndDiscardingEarly() {
        char[] data = new char[100 * 1024 + 5];
        Arrays.fill(data, 'A');
        append("\033]52;c;" + new String(data) + "\033x\\hidden\033\\visible");
        assertEquals(0, copies.size());
        assertEquals("visible", emulator.getSelectedText(0, 0, 79, 0));
    }

    private void append(String data) {
        byte[] bytes = data.getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
    }
}
