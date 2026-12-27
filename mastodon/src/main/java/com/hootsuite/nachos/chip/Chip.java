package com.hootsuite.nachos.chip;

import androidx.annotation.Nullable;

public interface Chip {

    CharSequence getText();

    @Nullable
    Object getData();

    int getWidth();

    void setState(int[] stateSet);
}
