package com.termux.view;

import com.termux.terminal.TerminalRow;

import java.util.Arrays;

/**
 * Copy of everything that decides how one {@link TerminalRow} is painted: its characters, the style of every
 * column and the cursor/selection span on it. A cached row display list is reused only while this still matches,
 * so a stale row can never be shown no matter which code path mutated the terminal buffer.
 * <p>
 * Comparisons use whole-array {@link Arrays#equals} and {@link System#arraycopy}: they are precompiled in the
 * boot image, so this stays cheap even in debuggable builds where app loops may run interpreted.
 */
final class TerminalRowSnapshot {

    private static final char[] NO_TEXT = new char[0];
    private static final long[] NO_STYLE = new long[0];

    private char[] mText = NO_TEXT;
    private int mTextLength = -1;
    private long[] mStyle = NO_STYLE;
    private int mColumns = -1;
    private int mCursorX;
    private int mSelectionX1;
    private int mSelectionX2;

    boolean matches(TerminalRow row, int columns, int cursorX, int selectionX1, int selectionX2) {
        if (mColumns != columns || mCursorX != cursorX || mSelectionX1 != selectionX1 || mSelectionX2 != selectionX2) {
            return false;
        }
        // Chars past getSpaceUsed() are compared too: a difference there only costs a re-record, never staleness.
        return row.getSpaceUsed() == mTextLength && Arrays.equals(row.mText, mText) && row.styleEquals(mStyle);
    }

    void capture(TerminalRow row, int columns, int cursorX, int selectionX1, int selectionX2) {
        final char[] text = row.mText;
        if (mText.length != text.length) mText = new char[text.length];
        System.arraycopy(text, 0, mText, 0, text.length);
        mTextLength = row.getSpaceUsed();
        if (mStyle.length != columns) mStyle = new long[columns];
        row.copyStyleTo(mStyle);
        mColumns = columns;
        mCursorX = cursorX;
        mSelectionX1 = selectionX1;
        mSelectionX2 = selectionX2;
    }

    void invalidate() {
        mColumns = -1;
        mTextLength = -1;
    }
}
