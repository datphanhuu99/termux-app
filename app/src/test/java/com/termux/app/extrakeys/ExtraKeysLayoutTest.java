package com.termux.app.extrakeys;

import static org.junit.Assert.*;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public class ExtraKeysLayoutTest {

    private static List<List<String>> rows(List<String>... r) {
        List<List<String>> out = new ArrayList<>();
        for (List<String> x : r) out.add(new ArrayList<>(x));
        return out;
    }

    @Test
    public void defaultHasNoGearAndNoPageKeys() {
        String enc = ExtraKeysLayout.encode(ExtraKeysLayout.DEFAULT_ROWS);
        assertEquals(2, ExtraKeysLayout.DEFAULT_ROWS.size());
        assertFalse(enc.contains("MENU"));
        assertFalse(enc.contains("PGUP"));
        assertFalse(enc.contains("PGDN"));
    }

    @Test
    public void encodeDecodeRoundTrip() {
        List<List<String>> r = rows(Arrays.asList("ESC", "|", "\""), Arrays.asList("CTRL", "MENU"));
        assertEquals(r, ExtraKeysLayout.decode(ExtraKeysLayout.encode(r)));
    }

    @Test
    public void decodeBlankIsNull() {
        assertNull(ExtraKeysLayout.decode(null));
        assertNull(ExtraKeysLayout.decode("  "));
        assertNull(ExtraKeysLayout.decode("\t\n\t"));
    }

    @Test
    public void emptyRowsAndKeysDropped() {
        List<List<String>> r = rows(Arrays.asList(" ", "A"), new ArrayList<>(), Arrays.asList("B"));
        assertEquals(rows(Arrays.asList("A"), Arrays.asList("B")), ExtraKeysLayout.decode(ExtraKeysLayout.encode(r)));
    }

    @Test
    public void toJsonEscapes() {
        assertEquals("[[\"ESC\", \"\\\"\", \"\\\\\"], [\"MENU\"]]",
            ExtraKeysLayout.toExtraKeysJson(rows(Arrays.asList("ESC", "\"", "\\"), Arrays.asList("MENU"))));
    }
}
