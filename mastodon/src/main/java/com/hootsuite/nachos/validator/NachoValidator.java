package com.hootsuite.nachos.validator;

import androidx.annotation.NonNull;

import com.hootsuite.nachos.tokenizer.ChipTokenizer;

public interface NachoValidator {

    boolean isValid(@NonNull ChipTokenizer chipTokenizer, CharSequence text);

    CharSequence fixText(@NonNull ChipTokenizer chipTokenizer, CharSequence invalidText);
}
