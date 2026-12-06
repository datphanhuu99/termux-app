package com.termux.app.remote;

/** Maps coordinates local to the fitted video surface into the encoded frame. */
final class RemoteCoordinates {
    private RemoteCoordinates() {}

    static Position map(float x, float y, int viewWidth, int viewHeight,
                        int frameWidth, int frameHeight, boolean clamp) {
        if (viewWidth <= 0 || viewHeight <= 0 || frameWidth <= 0 || frameHeight <= 0
            || Float.isNaN(x) || Float.isNaN(y) || Float.isInfinite(x) || Float.isInfinite(y)) return null;
        if (!clamp && (x < 0 || y < 0 || x >= viewWidth || y >= viewHeight)) return null;
        int mappedX = (int) ((double) x * frameWidth / viewWidth);
        int mappedY = (int) ((double) y * frameHeight / viewHeight);
        return new Position(Math.max(0, Math.min(frameWidth - 1, mappedX)),
            Math.max(0, Math.min(frameHeight - 1, mappedY)), frameWidth, frameHeight);
    }

    static final class Position {
        final int x;
        final int y;
        final int width;
        final int height;

        Position(int x, int y, int width, int height) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.height = height;
        }
    }
}
