package com.hootsuite.nachos;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.Color;
import android.graphics.Paint;
import android.text.Editable;
import android.text.Layout;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.AttributeSet;
import android.util.Log;
import android.util.Pair;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.Adapter;
import android.widget.AdapterView;
import android.widget.AutoCompleteTextView;
import android.widget.ListAdapter;
import android.widget.MultiAutoCompleteTextView;

import androidx.annotation.ColorInt;
import androidx.annotation.ColorRes;
import androidx.annotation.DimenRes;
import androidx.annotation.Dimension;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.hootsuite.nachos.chip.Chip;
import com.hootsuite.nachos.chip.ChipInfo;
import com.hootsuite.nachos.chip.ChipSpan;
import com.hootsuite.nachos.chip.ChipSpanChipCreator;
import com.hootsuite.nachos.terminator.ChipTerminatorHandler;
import com.hootsuite.nachos.terminator.DefaultChipTerminatorHandler;
import com.hootsuite.nachos.tokenizer.ChipTokenizer;
import com.hootsuite.nachos.tokenizer.SpanChipTokenizer;
import com.hootsuite.nachos.validator.ChipifyingNachoValidator;
import com.hootsuite.nachos.validator.IllegalCharacterIdentifier;
import com.hootsuite.nachos.validator.NachoValidator;

import org.joinmastodon.android.R;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

public class NachoTextView extends MultiAutoCompleteTextView implements TextWatcher, AdapterView.OnItemClickListener {

    private int mChipHorizontalSpacing = -1;
    private ColorStateList mChipBackground = null;
    private int mChipCornerRadius = -1;
    private int mChipTextColor = Color.TRANSPARENT;
    private int mChipTextSize = -1;
    private int mChipHeight = -1;
    private int mChipVerticalSpacing = -1;

    private int mDefaultPaddingTop = 0;
    private int mDefaultPaddingBottom = 0;

    private boolean mUsingDefaultPadding = true;

    @Nullable
    private OnChipClickListener mOnChipClickListener;
    private GestureDetector singleTapDetector;
    private boolean mEditChipOnTouchEnabled;
    private boolean mMoveChipToEndOnEdit;
    private boolean mChipifyUnterminatedTokensOnEdit;

    @Nullable
    private ChipTokenizer mChipTokenizer;
    @Nullable
    private ChipTerminatorHandler mChipTerminatorHandler;
    @Nullable
    private NachoValidator mNachoValidator;
    @Nullable
    private IllegalCharacterIdentifier illegalCharacterIdentifier;

    @Nullable
    private OnChipRemoveListener mOnChipRemoveListener;
    private List<Chip> mChipsToRemove = new ArrayList<>();
    private boolean mIgnoreTextChangedEvents;
    private int mTextChangedStart;
    private int mTextChangedEnd;
    private boolean mIsPasteEvent;

    private boolean mMeasured;

    private boolean mLayoutComplete;

    public NachoTextView(Context context) {
        super(context);
        init(null);
    }

    public NachoTextView(Context context, AttributeSet attrs) {
        super(context, attrs);
        init(attrs);
    }

    public NachoTextView(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init(attrs);
    }

    private void init(@Nullable AttributeSet attrs) {
        Context context = getContext();

        if (attrs != null) {
            TypedArray attributes = context.getTheme().obtainStyledAttributes(
                    attrs,
                    R.styleable.NachoTextView,
                    0,
                    R.style.DefaultChipSuggestionTextView);

            try {
                mChipHorizontalSpacing = attributes.getDimensionPixelSize(R.styleable.NachoTextView_chipHorizontalSpacing, -1);
                mChipBackground = attributes.getColorStateList(R.styleable.NachoTextView_chipBackground);
                mChipCornerRadius = attributes.getDimensionPixelSize(R.styleable.NachoTextView_chipCornerRadius, -1);
                mChipTextColor = attributes.getColor(R.styleable.NachoTextView_chipTextColor, Color.TRANSPARENT);
                mChipTextSize = attributes.getDimensionPixelSize(R.styleable.NachoTextView_chipTextSize, -1);
                mChipHeight = attributes.getDimensionPixelSize(R.styleable.NachoTextView_chipHeight, -1);
                mChipVerticalSpacing = attributes.getDimensionPixelSize(R.styleable.NachoTextView_chipVerticalSpacing, -1);
            } finally {
                attributes.recycle();
            }
        }

        mDefaultPaddingTop = getPaddingTop();
        mDefaultPaddingBottom = getPaddingBottom();

        singleTapDetector = new GestureDetector(getContext(), new SingleTapListener());

        setImeOptions(EditorInfo.IME_FLAG_NO_FULLSCREEN);
        addTextChangedListener(this);
        setChipTokenizer(new SpanChipTokenizer<>(context, new ChipSpanChipCreator(), ChipSpan.class));
        setChipTerminatorHandler(new DefaultChipTerminatorHandler());
        setOnItemClickListener(this);

        updatePadding();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec);

        if (!mMeasured && getWidth() > 0) {

            invalidateChips();
            mMeasured = true;
        }
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);

        if (!mLayoutComplete) {
            invalidateChips();
            mLayoutComplete = true;
        }
    }

    private void updatePadding() {
        if (mChipHeight != -1) {
            boolean chipsArePresent = !getAllChips().isEmpty();
            if (!chipsArePresent && mUsingDefaultPadding) {
                mUsingDefaultPadding = false;
                Paint paint = getPaint();
                Paint.FontMetricsInt fm = paint.getFontMetricsInt();
                int textHeight = fm.descent - fm.ascent;

                int newTextHeight = mChipHeight + (mChipVerticalSpacing != -1 ? mChipVerticalSpacing : 0);

                int paddingAdjustment = (newTextHeight - textHeight) / 2;
                super.setPadding(getPaddingLeft(), mDefaultPaddingTop + paddingAdjustment, getPaddingRight(), mDefaultPaddingBottom + paddingAdjustment);
            } else if (chipsArePresent && !mUsingDefaultPadding) {

                mUsingDefaultPadding = true;
                super.setPadding(getPaddingLeft(), mDefaultPaddingTop, getPaddingRight(), mDefaultPaddingBottom);
            }
        }
    }

    @Override
    public void setPadding(int left, int top, int right, int bottom) {

        super.setPadding(left, top, right, bottom);
        mDefaultPaddingTop = top;
        mDefaultPaddingBottom = bottom;
        updatePadding();
    }

    public int getChipHorizontalSpacing() {
        return mChipHorizontalSpacing;
    }

    public void setChipHorizontalSpacing(@DimenRes int chipHorizontalSpacingResId) {
        mChipHorizontalSpacing = getContext().getResources().getDimensionPixelSize(chipHorizontalSpacingResId);
        invalidateChips();
    }

    public ColorStateList getChipBackground() {
        return mChipBackground;
    }

    public void setChipBackgroundResource(@ColorRes int chipBackgroundResId) {
        setChipBackground(getContext().getColorStateList(chipBackgroundResId));
    }

    public void setChipBackground(ColorStateList chipBackground) {
        mChipBackground = chipBackground;
        invalidateChips();
    }

    @Dimension
    public int getChipCornerRadius() {
        return mChipCornerRadius;
    }

    public void setChipCornerRadiusResource(@DimenRes int chipCornerRadiusResId) {
        setChipCornerRadius(getContext().getResources().getDimensionPixelSize(chipCornerRadiusResId));
    }

    public void setChipCornerRadius(@Dimension int chipCornerRadius) {
        mChipCornerRadius = chipCornerRadius;
        invalidateChips();
    }

    public int getChipTextColor() {
        return mChipTextColor;
    }

    public void setChipTextColorResource(@ColorRes int chipTextColorResId) {
        setChipTextColor(getContext().getColor(chipTextColorResId));
    }

    public void setChipTextColor(@ColorInt int chipTextColor) {
        mChipTextColor = chipTextColor;
        invalidateChips();
    }

    public int getChipTextSize() {
        return mChipTextSize;
    }

    public void setChipTextSize(@DimenRes int chipTextSizeResId) {
        mChipTextSize = getContext().getResources().getDimensionPixelSize(chipTextSizeResId);
        invalidateChips();
    }

    public int getChipHeight() {
        return mChipHeight;
    }

    public void setChipHeight(@DimenRes int chipHeightResId) {
        mChipHeight = getContext().getResources().getDimensionPixelSize(chipHeightResId);
        invalidateChips();
    }

    public int getChipVerticalSpacing() {
        return mChipVerticalSpacing;
    }

    public void setChipVerticalSpacing(@DimenRes int chipVerticalSpacingResId) {
        mChipVerticalSpacing = getContext().getResources().getDimensionPixelSize(chipVerticalSpacingResId);
        invalidateChips();
    }

    @Nullable
    public ChipTokenizer getChipTokenizer() {
        return mChipTokenizer;
    }

    public void setChipTokenizer(@Nullable ChipTokenizer chipTokenizer) {
        mChipTokenizer = chipTokenizer;
        if (mChipTokenizer != null) {
            setTokenizer(new ChipTokenizerWrapper(mChipTokenizer));
        } else {
            setTokenizer(null);
        }
        invalidateChips();
    }

    public void setOnChipClickListener(@Nullable OnChipClickListener onChipClickListener) {
        mOnChipClickListener = onChipClickListener;
    }

    public void setOnChipRemoveListener(@Nullable OnChipRemoveListener onChipRemoveListener) {
        mOnChipRemoveListener = onChipRemoveListener;
    }

    public void setChipTerminatorHandler(@Nullable ChipTerminatorHandler chipTerminatorHandler) {
        mChipTerminatorHandler = chipTerminatorHandler;
    }

    public void setNachoValidator(@Nullable NachoValidator nachoValidator) {
        mNachoValidator = nachoValidator;
    }

    public void setChipTerminators(@Nullable Map<Character, Integer> chipTerminators) {
        if (mChipTerminatorHandler != null) {
            mChipTerminatorHandler.setChipTerminators(chipTerminators);
        }
    }

    public void addChipTerminator(char character, int behavior) {
        if (mChipTerminatorHandler != null) {
            mChipTerminatorHandler.addChipTerminator(character, behavior);
        }
    }

    public void setPasteBehavior(int pasteBehavior) {
        if (mChipTerminatorHandler != null) {
            mChipTerminatorHandler.setPasteBehavior(pasteBehavior);
        }
    }

    public void setIllegalCharacterIdentifier(@Nullable IllegalCharacterIdentifier illegalCharacterIdentifier) {
        this.illegalCharacterIdentifier = illegalCharacterIdentifier;
    }

    public void invalidateChips() {
        beginUnwatchedTextChange();

        if (mChipTokenizer != null) {
            Editable text = getText();
            int availableWidth = getWidth() - getCompoundPaddingLeft() - getCompoundPaddingRight();
            ChipConfiguration configuration = new ChipConfiguration(
                    mChipHorizontalSpacing,
                    mChipBackground,
                    mChipCornerRadius,
                    mChipTextColor,
                    mChipTextSize,
                    mChipHeight,
                    mChipVerticalSpacing,
                    availableWidth);

            mChipTokenizer.applyConfiguration(text, configuration);
        }

        endUnwatchedTextChange();
    }

    public void enableEditChipOnTouch(boolean moveChipToEnd, boolean chipifyUnterminatedTokens) {
        mEditChipOnTouchEnabled = true;
        mMoveChipToEndOnEdit = moveChipToEnd;
        mChipifyUnterminatedTokensOnEdit = chipifyUnterminatedTokens;
    }

    public void disableEditChipOnTouch() {
        mEditChipOnTouchEnabled = false;
    }

    public void setEditingChip(Chip chip, boolean moveChipToEnd) {
        if (mChipTokenizer == null) {
            return;
        }

        beginUnwatchedTextChange();

        Editable text = getText();
        if (moveChipToEnd) {

            text.append(chip.getText());

            mChipTokenizer.deleteChipAndPadding(chip, text);

            setSelection(text.length());
        } else {
            int chipStart = mChipTokenizer.findChipStart(chip, text);
            mChipTokenizer.revertChipToToken(chip, text);
            setSelection(mChipTokenizer.findTokenEnd(text, chipStart));
        }

        endUnwatchedTextChange();
    }

    @Override
    public boolean onTouchEvent(@NonNull MotionEvent event) {
        boolean wasHandled = false;
        clearChipStates();
        Chip touchedChip = findTouchedChip(event);
        if (touchedChip != null && isFocused() && singleTapDetector.onTouchEvent(event)) {
            touchedChip.setState(View.PRESSED_SELECTED_STATE_SET);
            if (onChipClicked(touchedChip)) {
                wasHandled = true;
            }
            if (mOnChipClickListener != null) {
                mOnChipClickListener.onChipClick(touchedChip, event);
            }
        }

        boolean superOnTouch = false;
        try {
            superOnTouch = super.onTouchEvent(event);
        } catch (NullPointerException e) {
            Log.w("Nacho", String.format("Error during touch event of type [%d]", event.getAction()), e);

        }

        return wasHandled || superOnTouch;
    }

    @Nullable
    private Chip findTouchedChip(MotionEvent event) {
        if (mChipTokenizer == null) {
            return null;
        }

        Editable text = getText();
        int offset = getOffsetForPosition(event.getX(), event.getY());
        List<Chip> chips = getAllChips();
        for (Chip chip : chips) {
            int chipStart = mChipTokenizer.findChipStart(chip, text);
            int chipEnd = mChipTokenizer.findChipEnd(chip, text);

            if (chipStart <= offset && offset <= chipEnd) {
                float startX = getXForIndex(chipStart);
                float endX = getXForIndex(chipEnd - 1);
                float eventX = event.getX();

                if (startX <= eventX && eventX <= endX) {
                    return chip;
                }
            }
        }
        return null;
    }

    public boolean onChipClicked(Chip chip) {
        boolean wasHandled = false;
        if (mEditChipOnTouchEnabled) {
            if (mChipifyUnterminatedTokensOnEdit) {
                chipifyAllUnterminatedTokens();
            }
            setEditingChip(chip, mMoveChipToEndOnEdit);
            wasHandled = true;
        }
        return wasHandled;
    }

    private float getXForIndex(int index) {
        Layout layout = getLayout();
        return layout.getPrimaryHorizontal(index);
    }

    private void clearChipStates() {
        for (Chip chip : getAllChips()) {
            chip.setState(View.EMPTY_STATE_SET);
        }
    }

    @Override
    public boolean onTextContextMenuItem(int id) {
        int start = getSelectionStart();
        int end = getSelectionEnd();
        switch (id) {
            case android.R.id.cut:
                try {
                    setClipboardData(ClipData.newPlainText(null, getTextWithPlainTextSpans(start, end)));
                } catch (StringIndexOutOfBoundsException e) {
                    throw new StringIndexOutOfBoundsException(
                            String.format(
                                    "%s \nError cutting text index [%s, %s] for text [%s] and substring [%s]",
                                    e.getMessage(),
                                    start,
                                    end,
                                    getText().toString(),
                                    getText().subSequence(start, end)));
                }
                getText().delete(getSelectionStart(), getSelectionEnd());
                return true;
            case android.R.id.copy:
                try {
                    setClipboardData(ClipData.newPlainText(null, getTextWithPlainTextSpans(start, end)));
                } catch (StringIndexOutOfBoundsException e) {
                    throw new StringIndexOutOfBoundsException(
                            String.format(
                                    "%s \nError copying text index [%s, %s] for text [%s] and substring [%s]",
                                    e.getMessage(),
                                    start,
                                    end,
                                    getText().toString(),
                                    getText().subSequence(start, end)));
                }
                return true;
            case android.R.id.paste:
                mIsPasteEvent = true;
                boolean returnValue = super.onTextContextMenuItem(id);
                mIsPasteEvent = false;
                return returnValue;
            default:
                return super.onTextContextMenuItem(id);
        }
    }

    private void setClipboardData(ClipData clip) {
        ClipboardManager clipboard = (ClipboardManager) getContext().
                getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(clip);
    }

    @Override
    public void performValidation() {
        if (mNachoValidator == null || mChipTokenizer == null) {
            super.performValidation();
            return;
        }

        CharSequence text = getText();
        if (!TextUtils.isEmpty(text) && !mNachoValidator.isValid(mChipTokenizer, text)) {
            setRawText(mNachoValidator.fixText(mChipTokenizer, text));
        }
    }

    private void beginUnwatchedTextChange() {
        mIgnoreTextChangedEvents = true;
    }

    private void endUnwatchedTextChange() {
        updatePadding();
        mIgnoreTextChangedEvents = false;
    }

    private void setRawText(CharSequence text) {
        beginUnwatchedTextChange();
        super.setText(text);
        endUnwatchedTextChange();
    }

    public void setText(@Nullable List<String> chipValues) {
        if (mChipTokenizer == null) {
            return;
        }
        beginUnwatchedTextChange();

        Editable text = getText();
        text.clear();

        if (chipValues != null) {
            for (String chipValue : chipValues) {
                CharSequence chippedText = mChipTokenizer.terminateToken(chipValue, null);
                text.append(chippedText);
            }
        }
        setSelection(text.length());

        endUnwatchedTextChange();
    }

    public void setTextWithChips(@Nullable List<ChipInfo> chips) {
        if (mChipTokenizer == null) {
            return;
        }
        beginUnwatchedTextChange();

        Editable text = getText();
        text.clear();

        if (chips != null) {
            for (ChipInfo chipInfo : chips) {
                CharSequence chippedText = mChipTokenizer.terminateToken(chipInfo.getText(), chipInfo.getData());
                text.append(chippedText);
            }
        }
        setSelection(text.length());
        endUnwatchedTextChange();
    }

    @Override
    public void onItemClick(AdapterView<?> adapterView, View view, int position, long id) {
        if (mChipTokenizer == null) {
            return;
        }
        Adapter adapter = getAdapter();
        if (adapter == null) {
            return;
        }
        beginUnwatchedTextChange();

        Object data = getDataForSuggestion(adapter, position);
        CharSequence text = getFilter().convertResultToString(adapter.getItem(position));

        clearComposingText();
        int end = getSelectionEnd();
        Editable editable = getText();
        int start = mChipTokenizer.findTokenStart(editable, end);

        start = Math.min(Math.max(0, start), editable.length());
        end = Math.min(Math.max(0, end), editable.length());
        if (end < start) {
            end = start;
        }

        editable.replace(start, end, mChipTokenizer.terminateToken(text, data));

        endUnwatchedTextChange();
    }

    protected Object getDataForSuggestion(@NonNull Adapter adapter, int position) {
        return adapter.getItem(position);
    }

    @Override
    protected void replaceText(CharSequence text) {

        if (mChipTokenizer == null) {
            super.replaceText(text);
        }
    }

    @Override
    public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        if (mIgnoreTextChangedEvents) {
            return;
        }

        mTextChangedStart = start;
        mTextChangedEnd = start + after;

        if (mChipTokenizer != null) {
            if (count > 0 && after < count) {
                int end = start + count;
                Editable message = getText();
                Chip[] chips = mChipTokenizer.findAllChips(start, end, message);

                for (Chip chip : chips) {
                    int spanStart = mChipTokenizer.findChipStart(chip, message);
                    int spanEnd = mChipTokenizer.findChipEnd(chip, message);
                    if ((spanStart < end) && (spanEnd > start)) {

                        mChipsToRemove.add(chip);
                    }
                }
            }
        }
    }

    @Override
    public void onTextChanged(@NonNull CharSequence textChanged, int start, int before, int count) {
    }

    @Override
    public void afterTextChanged(Editable message) {
        if (mIgnoreTextChangedEvents) {
            return;
        }

        beginUnwatchedTextChange();

        if (mChipTokenizer != null) {
            Iterator<Chip> iterator = mChipsToRemove.iterator();
            while (iterator.hasNext()) {
                Chip chip = iterator.next();
                iterator.remove();
                mChipTokenizer.deleteChip(chip, message);
                if (mOnChipRemoveListener != null) {
                    mOnChipRemoveListener.onChipRemove(chip);
                }
            }
        }

        if (message.length() >= mTextChangedEnd && message.length() >= mTextChangedStart) {
            handleTextChanged(mTextChangedStart, mTextChangedEnd);
        }

        endUnwatchedTextChange();
    }

    private void handleTextChanged(int start, int end) {
        if (start == end) {

            return;
        }

        Editable text = getText();
        CharSequence subText = text.subSequence(start, end);
        CharSequence withoutIllegalCharacters = removeIllegalCharacters(subText);

        if (withoutIllegalCharacters.length() < subText.length()) {
            text.replace(start, end, withoutIllegalCharacters);
            end = start + withoutIllegalCharacters.length();
            clearComposingText();
        }

        if (start == end) {

            return;
        }

        if (mChipTokenizer != null && mChipTerminatorHandler != null) {
            int newSelectionIndex = mChipTerminatorHandler.findAndHandleChipTerminators(mChipTokenizer, getText(), start, end, mIsPasteEvent);
            if (newSelectionIndex > 0) {
                setSelection(newSelectionIndex);
            }
        }
    }

    private CharSequence removeIllegalCharacters(CharSequence text) {
        StringBuilder newText = new StringBuilder();

        for (int i = 0; i < text.length(); i++) {
            char theChar = text.charAt(i);
            if (!isIllegalCharacter(theChar)) {
                newText.append(theChar);
            }
        }

        return newText;
    }

    private boolean isIllegalCharacter(char character) {
        if (illegalCharacterIdentifier != null) {
            return illegalCharacterIdentifier.isCharacterIllegal(character);
        }
        return false;
    }

    public void chipifyAllUnterminatedTokens() {
        beginUnwatchedTextChange();
        chipifyAllUnterminatedTokens(getText());
        endUnwatchedTextChange();
    }

    private void chipifyAllUnterminatedTokens(Editable text) {
        if (mChipTokenizer != null) {
            mChipTokenizer.terminateAllTokens(text);
        }
    }

    public void chipify(int start, int end) {
        beginUnwatchedTextChange();
        chipify(start, end, getText(), null);
        endUnwatchedTextChange();
    }

    private void chipify(int start, int end, Editable text, Object data) {
        if (mChipTokenizer != null) {
            CharSequence textToChip = text.subSequence(start, end);
            CharSequence chippedText = mChipTokenizer.terminateToken(textToChip, data);
            text.replace(start, end, chippedText);
        }
    }

    private CharSequence getTextWithPlainTextSpans(int start, int end) {
        Editable editable = getText();
        String selectedText = editable.subSequence(start, end).toString();

        if (mChipTokenizer != null) {
            List<Chip> chips = Arrays.asList(mChipTokenizer.findAllChips(start, end, editable));
            Collections.reverse(chips);
            for (Chip chip : chips) {
                String chipText = chip.getText().toString();
                int chipStart = mChipTokenizer.findChipStart(chip, editable) - start;
                int chipEnd = mChipTokenizer.findChipEnd(chip, editable) - start;
                selectedText = selectedText.substring(0, chipStart) + chipText + selectedText.substring(chipEnd, selectedText.length());
            }
        }
        return selectedText;
    }

    @NonNull
    public List<Chip> getAllChips() {
        Editable text = getText();
        return mChipTokenizer != null ? Arrays.asList(mChipTokenizer.findAllChips(0, text.length(), text)) : new ArrayList<Chip>();
    }

    @NonNull
    public List<String> getChipValues() {
        List<String> chipValues = new ArrayList<>();

        List<Chip> chips = getAllChips();
        for (Chip chip : chips) {
            chipValues.add(chip.getText().toString());
        }

        return chipValues;
    }

    @NonNull
    public List<String> getTokenValues() {
        List<String> tokenValues = new ArrayList<>();

        if (mChipTokenizer != null) {
            Editable text = getText();
            List<Pair<Integer, Integer>> unterminatedTokenIndexes = mChipTokenizer.findAllTokens(text);
            for (Pair<Integer, Integer> indexes : unterminatedTokenIndexes) {
                String tokenValue = text.subSequence(indexes.first, indexes.second).toString();
                tokenValues.add(tokenValue);
            }
        }

        return tokenValues;
    }

    @NonNull
    public List<String> getChipAndTokenValues() {
        List<String> chipAndTokenValues = new ArrayList<>();
        chipAndTokenValues.addAll(getChipValues());
        chipAndTokenValues.addAll(getTokenValues());
        return chipAndTokenValues;
    }

    @Override
    public String toString() {
        try {
            return getTextWithPlainTextSpans(0, getText().length()).toString();
        } catch (ClassCastException ex) {
            return super.toString();
        } catch (StringIndexOutOfBoundsException e) {
            throw new StringIndexOutOfBoundsException(String.format("%s \nError converting toString() [%s]", e.getMessage(), getText().toString()));
        }
    }

    private class ChipTokenizerWrapper implements Tokenizer {

        @NonNull
        private ChipTokenizer mChipTokenizer;

        public ChipTokenizerWrapper(@NonNull ChipTokenizer chipTokenizer) {
            mChipTokenizer = chipTokenizer;
        }

        @Override
        public int findTokenStart(CharSequence text, int cursor) {
            return mChipTokenizer.findTokenStart(text, cursor);
        }

        @Override
        public int findTokenEnd(CharSequence text, int cursor) {
            return mChipTokenizer.findTokenEnd(text, cursor);
        }

        @Override
        public CharSequence terminateToken(CharSequence text) {
            return mChipTokenizer.terminateToken(text, null);
        }
    }

    public interface OnChipClickListener {

        void onChipClick(Chip chip, MotionEvent event);
    }

    public interface OnChipRemoveListener {

        void onChipRemove(Chip chip);
    }

    private class SingleTapListener extends GestureDetector.SimpleOnGestureListener {

        @Override
        public boolean onSingleTapUp(MotionEvent e) {
            return true;
        }
    }
}
