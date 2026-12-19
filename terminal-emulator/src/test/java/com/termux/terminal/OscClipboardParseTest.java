package com.termux.terminal;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;

public class OscClipboardParseTest extends TerminalTestCase {

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    public void testDecodeSelectors() {
        assertEquals("hi", OscClipboard.decode("c;" + b64("hi")));
        assertEquals("hi", OscClipboard.decode("p;" + b64("hi")));
        assertEquals("hi", OscClipboard.decode(";" + b64("hi")));
        assertEquals("hi", OscClipboard.decode("s0;" + b64("hi")));
        assertNull(OscClipboard.decode("x;" + b64("hi")));
    }

    public void testDecodeIgnoresQueriesAndInvalidData() {
        assertNull(OscClipboard.decode("c;?"));
        assertNull(OscClipboard.decode("c;"));
        assertNull(OscClipboard.decode("c;not*base64"));
        assertNull(OscClipboard.decode("c;aGk=aGk="));
        assertNull(OscClipboard.decode("nosemicolon"));
    }

    public void testDecodeLenientBase64() {
        assertEquals("hi", OscClipboard.decode("c;aGk"));             // missing padding
        assertEquals("Tiếng Việt ✓", OscClipboard.decode("c;" + b64("Tiếng Việt ✓")));
        String wrapped = b64("line one\nline two\n").replaceAll("(.{8})", "$1\n");
        assertEquals("line one\nline two\n", OscClipboard.decode("c;" + wrapped));
    }

    public void testOsc52WithBellAndStringTerminator() {
        withTerminalSized(10, 3);
        enterString("\033]52;c;" + b64("Hello, world") + "\007");
        enterString("\033]52;;" + b64("from tmux") + "\033\\");
        assertEquals(Arrays.asList("Hello, world", "from tmux"), mOutput.clipboardPuts);
        assertLineIs(0, "          ");
    }

    public void testOsc52WrappedBase64AcrossLines() {
        withTerminalSized(10, 3);
        String wrapped = b64("copied with base64 -w76 style output").replaceAll("(.{20})", "$1\r\n");
        enterString("\033]52;c;" + wrapped + "\007");
        assertEquals(Arrays.asList("copied with base64 -w76 style output"), mOutput.clipboardPuts);
    }

    public void testOsc52LongPayload() {
        withTerminalSized(10, 3);
        StringBuilder text = new StringBuilder();
        while (text.length() < 60 * 1024) text.append("0123456789abcdef\n");
        enterString("\033]52;c;" + b64(text.toString()) + "\007");
        assertEquals(1, mOutput.clipboardPuts.size());
        assertEquals(text.toString(), mOutput.clipboardPuts.get(0));
        enterString("ok");
        assertLineIs(0, "ok        ");
    }

    public void testOsc52QueryDoesNotCopy() {
        withTerminalSized(10, 3);
        enterString("\033]52;c;?\007");
        assertTrue(mOutput.clipboardPuts.isEmpty());
    }
}
