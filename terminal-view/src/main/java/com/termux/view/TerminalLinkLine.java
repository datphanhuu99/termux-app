package com.termux.view;

import com.termux.terminal.TerminalBuffer;
import com.termux.terminal.TerminalEmulator;
import com.termux.terminal.TerminalRow;

import java.util.List;

/** Maps link offsets in a wrapped logical line back to the terminal's physical rows. */
final class TerminalLinkLine {
    /** Finds [start, end) link ranges in text. */
    interface LinkFinder {
        List<int[]> find(String text);
    }

    /** Max rows joined in each direction when guessing wraps that the terminal did not record. */
    static final int MAX_GUESSED_ROWS = 16;

    final int firstRow;
    final int lastRow;
    final String text;
    final List<int[]> ranges;
    private final int[] rowOffsets;

    TerminalLinkLine(TerminalEmulator emulator, int row, LinkFinder finder) {
        TerminalBuffer screen = emulator.getScreen();
        int columns = emulator.mColumns;
        int first = row;
        int last = row;
        int firstAvailable = -screen.getActiveTranscriptRows();
        int guessed = 0;
        while (first > firstAvailable && continuesOnNextRow(screen, first - 1, columns)
            && (screen.getLineWrap(first - 1) || guessed++ < MAX_GUESSED_ROWS)) first--;
        guessed = 0;
        while (last < emulator.mRows - 1 && continuesOnNextRow(screen, last, columns)
            && (screen.getLineWrap(last) || guessed++ < MAX_GUESSED_ROWS)) last++;
        firstRow = first;
        lastRow = last;

        rowOffsets = new int[lastRow - firstRow + 1];
        StringBuilder line = new StringBuilder();
        for (int y = firstRow; y <= lastRow; y++) {
            rowOffsets[y - firstRow] = line.length();
            line.append(screen.getSelectedText(0, y, columns, y));
        }
        text = line.toString();
        ranges = finder.find(text);
    }

    /**
     * True if row continues on row + 1: either the terminal recorded an auto-wrap, or (for
     * programs like tmux/amux that redraw rows with cursor moves and never set the wrap flag)
     * the row is filled to the last column and the next row starts with a non-blank cell.
     */
    static boolean continuesOnNextRow(TerminalBuffer screen, int row, int columns) {
        if (screen.getLineWrap(row)) return true;
        TerminalRow current = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row));
        TerminalRow next = screen.allocateFullLineIfNecessary(screen.externalToInternalRow(row + 1));
        return !isBlank(current, columns - 1) && !isBlank(next, 0);
    }

    private static boolean isBlank(TerminalRow row, int column) {
        char c = row.mText[row.findStartOfColumn(column)];
        return c == ' ' || c == 0;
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
