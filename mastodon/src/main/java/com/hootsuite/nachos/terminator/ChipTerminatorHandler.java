package com.hootsuite.nachos.terminator;

import android.text.Editable;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hootsuite.nachos.tokenizer.ChipTokenizer;

import java.util.Map;

public interface ChipTerminatorHandler {

    int BEHAVIOR_CHIPIFY_ALL = 0;

    int BEHAVIOR_CHIPIFY_CURRENT_TOKEN = 1;

    int BEHAVIOR_CHIPIFY_TO_TERMINATOR = 2;

    int PASTE_BEHAVIOR_USE_DEFAULT = -1;

    void setChipTerminators(@Nullable Map<Character, Integer> chipTerminators);

    void addChipTerminator(char character, int behavior);

    void setPasteBehavior(int pasteBehavior);

    int findAndHandleChipTerminators(@NonNull ChipTokenizer tokenizer, @NonNull Editable text, int start, int end, boolean isPasteEvent);
}
