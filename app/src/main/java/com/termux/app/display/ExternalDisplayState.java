package com.termux.app.display;

import java.util.Arrays;

/** Android-free state and decisions for external-display presentation. */
public final class ExternalDisplayState {

    public static final int NO_DISPLAY = -1;

    private final int mMinimumTextSize;
    private final int mMaximumTextSize;
    private final int mTextSizeStep;
    private int mTextSize;
    private int[] mDisplayIds = new int[0];
    private int mPresentingDisplayId = NO_DISPLAY;

    public ExternalDisplayState(int minimumTextSize, int maximumTextSize, int textSizeStep,
                                int initialTextSize) {
        if (minimumTextSize <= 0 || maximumTextSize < minimumTextSize || textSizeStep <= 0)
            throw new IllegalArgumentException("Invalid text-size range");
        mMinimumTextSize = minimumTextSize;
        mMaximumTextSize = maximumTextSize;
        mTextSizeStep = textSizeStep;
        setTextSize(initialTextSize);
    }

    public void setAvailableDisplayIds(int[] displayIds) {
        mDisplayIds = displayIds == null ? new int[0] : Arrays.copyOf(displayIds, displayIds.length);
        if (mPresentingDisplayId != NO_DISPLAY && !containsDisplay(mPresentingDisplayId))
            mPresentingDisplayId = NO_DISPLAY;
    }

    public boolean hasExternalDisplay() {
        return mDisplayIds.length > 0;
    }

    public int chooseDefaultDisplay() {
        return hasExternalDisplay() ? mDisplayIds[0] : NO_DISPLAY;
    }

    public boolean startPresenting(int displayId) {
        if (!containsDisplay(displayId)) return false;
        mPresentingDisplayId = displayId;
        return true;
    }

    public void stopPresenting() {
        mPresentingDisplayId = NO_DISPLAY;
    }

    public boolean isPresenting() {
        return mPresentingDisplayId != NO_DISPLAY;
    }

    public int getPresentingDisplayId() {
        return mPresentingDisplayId;
    }

    public int getTextSize() {
        return mTextSize;
    }

    public int setTextSize(int textSize) {
        mTextSize = Math.max(mMinimumTextSize, Math.min(mMaximumTextSize, textSize));
        return mTextSize;
    }

    public int increaseTextSize() {
        return setTextSize(mTextSize + mTextSizeStep);
    }

    public int decreaseTextSize() {
        return setTextSize(mTextSize - mTextSizeStep);
    }

    private boolean containsDisplay(int displayId) {
        for (int availableDisplayId : mDisplayIds) {
            if (availableDisplayId == displayId) return true;
        }
        return false;
    }
}
