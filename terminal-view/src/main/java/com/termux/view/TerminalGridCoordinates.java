package com.termux.view;

/** Maps view pixels to zero-based cells, including negative rows in scrollback. */
final class TerminalGridCoordinates {

    private TerminalGridCoordinates() {}

    static int[] cellAt(float x, float y, float cellWidth, int cellHeight, int topInset,
                        int columns, int rows, int topRow) {
        int column = Math.max(0, Math.min(columns - 1, (int) (x / cellWidth)));
        int row = Math.max(0, Math.min(rows - 1, (int) ((y - topInset) / cellHeight)));
        return new int[] {column, topRow + row};
    }
}
