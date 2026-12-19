package com.termux.terminal;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/** Parses OSC 52 ("52;Pc;Pd") clipboard write requests. */
public final class OscClipboard {

    private OscClipboard() {}

    /**
     * Decode the text of an OSC 52 write request (the part after "52;").
     *
     * @return the text to copy, or null for queries ("?"), clear requests, other selections
     *         we do not own, and malformed data.
     */
    public static String decode(String textParameter) {
        if (textParameter == null) return null;
        int separator = textParameter.indexOf(';');
        if (separator < 0) return null;
        // Pc: empty or any of c,p,q,s,0-7. We map all of them to the Android clipboard.
        String selection = textParameter.substring(0, separator);
        for (int i = 0; i < selection.length(); i++) {
            if ("cpqs01234567".indexOf(selection.charAt(i)) < 0) return null;
        }
        String payload = textParameter.substring(separator + 1);
        if (payload.isEmpty() || payload.equals("?")) return null;
        byte[] decoded = decodeBase64(payload);
        if (decoded == null || decoded.length == 0) return null;
        return new String(decoded, StandardCharsets.UTF_8);
    }

    /** Lenient base64: ignores whitespace, accepts missing padding, rejects other characters. */
    static byte[] decodeBase64(String input) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(input.length() * 3 / 4);
        int buffer = 0, bits = 0;
        boolean padding = false;
        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            int value;
            if (c >= 'A' && c <= 'Z') value = c - 'A';
            else if (c >= 'a' && c <= 'z') value = c - 'a' + 26;
            else if (c >= '0' && c <= '9') value = c - '0' + 52;
            else if (c == '+' || c == '-') value = 62;
            else if (c == '/' || c == '_') value = 63;
            else if (c == '=') { padding = true; continue; }
            else if (c == '\n' || c == '\r' || c == ' ' || c == '\t') continue;
            else return null;
            if (padding) return null; // data after padding
            buffer = (buffer << 6) | value;
            bits += 6;
            if (bits >= 8) {
                bits -= 8;
                out.write((buffer >> bits) & 0xFF);
            }
        }
        return out.toByteArray();
    }
}
