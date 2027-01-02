package com.termux.view;

import com.termux.terminal.TerminalRow;

import org.junit.Assert;
import org.junit.Test;

public class TerminalRowSnapshotTest {

    private static final int COLUMNS = 8;
    private static final long PLAIN = 0L;
    private static final long OTHER_STYLE = 1L;

    private static TerminalRow row(String text) {
        TerminalRow row = new TerminalRow(COLUMNS, PLAIN);
        for (int i = 0; i < text.length(); i++) row.setChar(i, text.charAt(i), PLAIN);
        return row;
    }

    private static TerminalRowSnapshot captured(TerminalRow row) {
        TerminalRowSnapshot snapshot = new TerminalRowSnapshot();
        snapshot.capture(row, COLUMNS, -1, -1, -1);
        return snapshot;
    }

    @Test
    public void unchangedRowMatches() {
        TerminalRow row = row("ls -la");
        Assert.assertTrue(captured(row).matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void newSnapshotNeverMatches() {
        Assert.assertFalse(new TerminalRowSnapshot().matches(row(""), COLUMNS, -1, -1, -1));
    }

    @Test
    public void textChangeIsDetected() {
        TerminalRow row = row("abc");
        TerminalRowSnapshot snapshot = captured(row);
        row.setChar(1, 'x', PLAIN);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void styleOnlyChangeIsDetected() {
        TerminalRow row = row("abc");
        TerminalRowSnapshot snapshot = captured(row);
        row.setChar(2, 'c', OTHER_STYLE);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void styleChangeOnBlankColumnIsDetected() {
        TerminalRow row = row("a");
        TerminalRowSnapshot snapshot = captured(row);
        row.setChar(COLUMNS - 1, ' ', OTHER_STYLE);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void wideCharChangesLengthAndIsDetected() {
        TerminalRow row = row("ab");
        TerminalRowSnapshot snapshot = captured(row);
        row.setChar(0, 0x1F600, PLAIN);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void clearIsDetected() {
        TerminalRow row = row("abc");
        TerminalRowSnapshot snapshot = captured(row);
        row.clear(PLAIN);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }

    @Test
    public void cursorSelectionAndColumnsAreKeys() {
        TerminalRow row = row("abc");
        TerminalRowSnapshot snapshot = captured(row);
        Assert.assertFalse(snapshot.matches(row, COLUMNS, 1, -1, -1));
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, 0, 3));
        Assert.assertFalse(snapshot.matches(row, COLUMNS - 1, -1, -1, -1));
        snapshot.capture(row, COLUMNS, 1, -1, -1);
        Assert.assertTrue(snapshot.matches(row, COLUMNS, 1, -1, -1));
    }

    @Test
    public void invalidateForcesRedraw() {
        TerminalRow row = row("abc");
        TerminalRowSnapshot snapshot = captured(row);
        snapshot.invalidate();
        Assert.assertFalse(snapshot.matches(row, COLUMNS, -1, -1, -1));
    }
}
