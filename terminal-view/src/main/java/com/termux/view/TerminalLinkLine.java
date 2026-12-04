package com.termux.view;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;

import java.util.List;

/** Maps link offsets in a wrapped logical line back to the terminal's physical rows. */
final class TerminalLinkLine {
    final int firstRow;
    final int lastRow;
    final String text;
    final List<int[]> ranges;
    private final int[] rowOffsets;

    TerminalLinkLine(TerminalEmulator emulator, int row, TerminalViewClient client) {
        TerminalBuffer screen = emulator.getScreen();
        int first = row;
        int last = row;
        int firstAvailable = -screen.getActiveTranscriptRows();
        while (first > firstAvailable && screen.getLineWrap(first - 1)) first--;
        while (last < emulator.mRows - 1 && screen.getLineWrap(last)) last++;
        firstRow = first;
        lastRow = last;

        rowOffsets = new int[lastRow - firstRow + 1];
        StringBuilder line = new StringBuilder();
        for (int y = firstRow; y <= lastRow; y++) {
            rowOffsets[y - firstRow] = line.length();
            line.append(screen.getSelectedText(0, y, emulator.mColumns, y));
        }
        text = line.toString();
        ranges = client.findTerminalLinks(text);
    }

    int offsetAt(int row, int charIndex) {
        return rowOffsets[row - firstRow] + charIndex;
    }

    String linkAt(int row, int charIndex) {
        if (ranges == null) return null;
        int offset = offsetAt(row, charIndex);
        for (int[] range : ranges) {
            if (offset < range[0]) break;
            if (offset < range[1]) return text.substring(range[0], range[1]);
        }
        return null;
    }
}
