package com.termux.view;

/** Pure calculations for fitting a fixed terminal grid into a view. */
public final class TerminalGridFit {

    private TerminalGridFit() {}

    /**
     * Return the largest integer text size whose measured cell grid fits in the supplied bounds.
     * Cell measurements are expressed as ratios to a reference text size since font metrics scale
     * linearly with text size.
     */
    public static int findLargestTextSize(int viewWidth, int viewHeight, int columns, int rows,
                                         float cellWidthPerTextSize, float cellHeightPerTextSize,
                                         int minimumTextSize, int maximumTextSize) {
        if (viewWidth <= 0 || viewHeight <= 0 || columns <= 0 || rows <= 0 ||
            cellWidthPerTextSize <= 0 || cellHeightPerTextSize <= 0 ||
            minimumTextSize <= 0 || maximumTextSize < minimumTextSize) {
            return minimumTextSize;
        }

        double widthLimitedSize = viewWidth / (columns * (double) cellWidthPerTextSize);
        double heightLimitedSize = viewHeight / (rows * (double) cellHeightPerTextSize);
        int fittedSize = (int) Math.floor(Math.min(widthLimitedSize, heightLimitedSize));
        return Math.max(minimumTextSize, Math.min(maximumTextSize, fittedSize));
    }
}
