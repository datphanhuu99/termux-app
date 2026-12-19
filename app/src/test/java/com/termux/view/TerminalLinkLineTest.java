package com.termux.view;

import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalOutput;
import com.termux.terminal.TerminalRow;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class TerminalLinkLineTest {
    private static final Pattern URL = Pattern.compile("https?://\\S+");
    private static final TerminalLinkLine.LinkFinder FINDER = text -> {
        List<int[]> out = new ArrayList<>();
        Matcher m = URL.matcher(text);
        while (m.find()) out.add(new int[] {m.start(), m.end()});
        return out;
    };

    private static TerminalEmulator emulator(int columns, int rows, String input) {
        TerminalOutput output = new TerminalOutput() {
            @Override public void write(byte[] data, int offset, int count) {}
            @Override public void titleChanged(String oldTitle, String newTitle) {}
            @Override public void onCopyTextToClipboard(String text) {}
            @Override public void onPasteTextFromClipboard() {}
            @Override public void onBell() {}
            @Override public void onColorsChanged() {}
        };
        TerminalEmulator emulator = new TerminalEmulator(output, columns, rows, 10, 20, rows * 2, null);
        byte[] bytes = input.getBytes(StandardCharsets.UTF_8);
        emulator.append(bytes, bytes.length);
        return emulator;
    }

    private static String linkAt(TerminalEmulator emulator, int column, int row) {
        TerminalRow line = emulator.getScreen().allocateFullLineIfNecessary(emulator.getScreen().externalToInternalRow(row));
        return new TerminalLinkLine(emulator, row, FINDER).linkAt(row, line.findStartOfColumn(column));
    }

    @Test
    public void findsUrlSoftWrappedByTheTerminal() {
        TerminalEmulator e = emulator(10, 4, "see https://example.org/abc ok");
        assertEquals("https://example.org/abc", linkAt(e, 5, 0));
        assertEquals("https://example.org/abc", linkAt(e, 2, 2));
    }

    @Test
    public void findsUrlWrappedByTmuxRedraw() {
        // tmux/amux draw each row with cursor moves, so no wrap flag is recorded.
        TerminalEmulator e = emulator(10, 4, "\033[1;1Hgo https:/\033[2;1H/example.o\033[3;1Hrg/x");
        assertEquals("https://example.org/x", linkAt(e, 0, 1));
        assertEquals("https://example.org/x", linkAt(e, 1, 2));
        assertEquals("https://example.org/x", linkAt(e, 5, 0));
    }

    @Test
    public void doesNotJoinRowsSeparatedByBlankCells() {
        TerminalEmulator e = emulator(20, 4, "\033[1;1Hhttps://a.org/x\033[2;1Hmore");
        assertEquals("https://a.org/x", linkAt(e, 3, 0));
        assertNull(linkAt(e, 1, 1));
    }
}
