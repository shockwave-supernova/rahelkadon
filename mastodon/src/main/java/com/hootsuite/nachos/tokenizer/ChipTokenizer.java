package com.hootsuite.nachos.tokenizer;

import android.text.Editable;
import android.text.Spanned;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hootsuite.nachos.ChipConfiguration;
import com.hootsuite.nachos.chip.Chip;

import java.util.List;

public interface ChipTokenizer {

    void applyConfiguration(Editable text, ChipConfiguration chipConfiguration);

    int findTokenStart(CharSequence text, int cursor);

    int findTokenEnd(CharSequence text, int cursor);

    @NonNull
    List<Pair<Integer, Integer>> findAllTokens(CharSequence text);

    CharSequence terminateToken(CharSequence text, @Nullable Object data);

    void terminateAllTokens(Editable text);

    int findChipStart(Chip chip, Spanned text);

    int findChipEnd(Chip chip, Spanned text);

    @NonNull
    Chip[] findAllChips(int start, int end, Spanned text);

    void revertChipToToken(Chip chip, Editable text);

    void deleteChip(Chip chip, Editable text);

    void deleteChipAndPadding(Chip chip, Editable text);
}
