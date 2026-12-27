package com.hootsuite.nachos.tokenizer;

import android.text.Editable;
import android.text.Spanned;
import android.util.Pair;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hootsuite.nachos.ChipConfiguration;
import com.hootsuite.nachos.chip.Chip;

import java.util.ArrayList;
import java.util.List;

public abstract class BaseChipTokenizer implements ChipTokenizer {

    @Override
    public void applyConfiguration(Editable text, ChipConfiguration chipConfiguration) {

    }

    @Override
    public int findTokenStart(CharSequence charSequence, int i) {

        return 0;
    }

    @Override
    public int findTokenEnd(CharSequence charSequence, int i) {

        return 0;
    }

    @NonNull
    @Override
    public List<Pair<Integer, Integer>> findAllTokens(CharSequence text) {

        return new ArrayList<>();
    }

    @Override
    public CharSequence terminateToken(CharSequence charSequence, @Nullable Object data) {

        return charSequence;
    }

    @Override
    public void terminateAllTokens(Editable text) {

    }

    @Override
    public int findChipStart(Chip chip, Spanned text) {

        return 0;
    }

    @Override
    public int findChipEnd(Chip chip, Spanned text) {

        return 0;
    }

    @NonNull
    @Override
    public Chip[] findAllChips(int start, int end, Spanned text) {
        return new Chip[]{};
    }

    @Override
    public void revertChipToToken(Chip chip, Editable text) {

    }

    @Override
    public void deleteChip(Chip chip, Editable text) {

    }

    @Override
    public void deleteChipAndPadding(Chip chip, Editable text) {

    }
}
