package com.termux.app.display;

/** Pointer position in display pixels, driven by the phone touchpad or mouse. */
final class TouchpadPointer {

    static final long IDLE_TIMEOUT_MS = 3000;
    private static final double FULL_ACCELERATION_SPEED = 1.5; // dp/ms
    private static final double MAX_EXTRA_GAIN = 0.5;

    private int mWidth;
    private int mHeight;
    private float mDensity;
    private float mX;
    private float mY;
    private long mVisibleUntil;

    void setBounds(int width, int height, float density) {
        if (width <= 0 || height <= 0) return;
        if (mWidth == 0) {
            mX = (width - 1) / 2f;
            mY = (height - 1) / 2f;
        }
        mWidth = width;
        mHeight = height;
        mDensity = density;
        mX = clamp(mX, width);
        mY = clamp(mY, height);
    }

    boolean move(float dx, float dy, long elapsedMs, long now) {
        if (mWidth == 0 || (dx == 0 && dy == 0)) return false;

        double speed = Math.hypot(dx, dy) / Math.max(1, elapsedMs);
        double gain = 1 + MAX_EXTRA_GAIN * Math.min(1, speed / FULL_ACCELERATION_SPEED);
        mX = clamp(mX + (float) (dx * gain * mDensity), mWidth);
        mY = clamp(mY + (float) (dy * gain * mDensity), mHeight);
        return show(now);
    }

    boolean show(long now) {
        if (mWidth == 0) return false;
        mVisibleUntil = now + IDLE_TIMEOUT_MS;
        return true;
    }

    boolean moveTo(float horizontalFraction, float verticalFraction, long now) {
        if (!show(now)) return false;
        mX = clamp(horizontalFraction * (mWidth - 1), mWidth);
        mY = clamp(verticalFraction * (mHeight - 1), mHeight);
        return true;
    }

    float getX() {
        return mX;
    }

    float getY() {
        return mY;
    }

    boolean isVisible(long now) {
        return now < mVisibleUntil;
    }

    void hide() {
        mVisibleUntil = 0;
    }

    private static float clamp(float coordinate, int size) {
        return Math.max(0, Math.min(coordinate, size - 1));
    }
}
