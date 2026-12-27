package com.hootsuite.nachos.chip;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hootsuite.nachos.ChipConfiguration;

public interface ChipCreator<C extends Chip> {

    C createChip(@NonNull Context context, @NonNull CharSequence text, @Nullable Object data);

    C createChip(@NonNull Context context, @NonNull C existingChip);

    void configureChip(@NonNull C chip, @NonNull ChipConfiguration chipConfiguration);
}
