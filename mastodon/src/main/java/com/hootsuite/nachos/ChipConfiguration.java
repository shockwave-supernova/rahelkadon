package com.hootsuite.nachos;

import android.content.res.ColorStateList;

public class ChipConfiguration {

    private final int mChipHorizontalSpacing;
    private final ColorStateList mChipBackground;
    private final int mChipCornerRadius;
    private final int mChipTextColor;
    private final int mChipTextSize;
    private final int mChipHeight;
    private final int mChipVerticalSpacing;
    private final int mMaxAvailableWidth;

    ChipConfiguration(int chipHorizontalSpacing,
                      ColorStateList chipBackground,
                      int chipCornerRadius,
                      int chipTextColor,
                      int chipTextSize,
                      int chipHeight,
                      int chipVerticalSpacing,
                      int maxAvailableWidth) {
        mChipHorizontalSpacing = chipHorizontalSpacing;
        mChipBackground = chipBackground;
        mChipCornerRadius = chipCornerRadius;
        mChipTextColor = chipTextColor;
        mChipTextSize = chipTextSize;
        mChipHeight = chipHeight;
        mChipVerticalSpacing = chipVerticalSpacing;
        mMaxAvailableWidth = maxAvailableWidth;
    }

    public int getChipHorizontalSpacing() {
        return mChipHorizontalSpacing;
    }

    public ColorStateList getChipBackground() {
        return mChipBackground;
    }

    public int getChipCornerRadius() {
        return mChipCornerRadius;
    }

    public int getChipTextColor() {
        return mChipTextColor;
    }

    public int getChipTextSize() {
        return mChipTextSize;
    }

    public int getChipHeight() {
        return mChipHeight;
    }

    public int getChipVerticalSpacing() {
        return mChipVerticalSpacing;
    }

    public int getMaxAvailableWidth() {
        return mMaxAvailableWidth;
    }
}
