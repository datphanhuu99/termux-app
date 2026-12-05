package com.termux.view;

import org.junit.Test;

import static org.junit.Assert.assertArrayEquals;

public class TerminalGridCoordinatesTest {

    @Test
    public void usesFractionalCellWidthAndRendererTopOffset() {
        assertArrayEquals(new int[] {1, 0}, cell(14.9f, 12f, 0));
        assertArrayEquals(new int[] {2, 1}, cell(15f, 13f, 0));
    }

    @Test
    public void clampsPaddingAndCoordinatesBeyondTheGrid() {
        assertArrayEquals(new int[] {0, 0}, cell(-2f, 2f, 0));
        assertArrayEquals(new int[] {3, 2}, cell(40f, 60f, 0));
    }

    @Test
    public void selectionUsesTranscriptRows() {
        assertArrayEquals(new int[] {2, -7}, cell(15f, 13f, -8));
        assertArrayEquals(new int[] {0, -8}, cell(0f, 0f, -8));
    }

    private int[] cell(float x, float y, int topRow) {
        return TerminalGridCoordinates.cellAt(x, y, 7.5f, 10, 3, 4, 3, topRow);
    }
}
