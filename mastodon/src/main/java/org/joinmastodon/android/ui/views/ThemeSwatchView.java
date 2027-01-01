package org.joinmastodon.android.ui.views;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;

import org.joinmastodon.android.R;
import org.joinmastodon.android.ui.utils.UiUtils;

import me.grishka.appkit.utils.V;

public class ThemeSwatchView extends View {
	private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint borderPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Path clipPath = new Path();
	private final RectF bounds = new RectF();

	private @ColorInt int bgColor;
	private @ColorInt int surfaceColor;
	private @ColorInt int accentColor;
	private final float cornerRadius;

	private final @ColorInt int defaultBorderColor;

	public ThemeSwatchView(Context context) {
		this(context, null);
	}

	public ThemeSwatchView(Context context, @Nullable AttributeSet attrs) {
		this(context, attrs, 0);
	}

	public ThemeSwatchView(Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
		super(context, attrs, defStyleAttr);
		cornerRadius = V.dp(12);
		fillPaint.setStyle(Paint.Style.FILL);
		borderPaint.setStyle(Paint.Style.STROKE);
		borderPaint.setStrokeWidth(V.dp(1));
		defaultBorderColor = UiUtils.getThemeColor(context, R.attr.colorM3OutlineVariant);
		borderPaint.setColor(defaultBorderColor);
	}

	public void setColors(@ColorInt int bgColor, @ColorInt int surfaceColor, @ColorInt int accentColor) {
		setColors(bgColor, surfaceColor, accentColor, defaultBorderColor);
	}

	public void setColors(@ColorInt int bgColor, @ColorInt int surfaceColor, @ColorInt int accentColor, @ColorInt int borderColor) {
		this.bgColor = bgColor;
		this.surfaceColor = surfaceColor;
		this.accentColor = accentColor;
		borderPaint.setColor(borderColor);
		invalidate();
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		float halfStroke = borderPaint.getStrokeWidth() / 2f;
		bounds.set(halfStroke, halfStroke, w - halfStroke, h - halfStroke);
		clipPath.reset();
		clipPath.addRoundRect(bounds, cornerRadius, cornerRadius, Path.Direction.CW);
	}

	@Override
	protected void onDraw(Canvas canvas) {
		if (getWidth() <= 0 || getHeight() <= 0) return;

		int save = canvas.save();
		canvas.clipPath(clipPath);

		float w = getWidth();
		float h = getHeight();
		float x1 = w * 0.42f;
		float x2 = w * 0.72f;

		fillPaint.setColor(bgColor);
		canvas.drawRect(0, 0, x1, h, fillPaint);

		fillPaint.setColor(surfaceColor);
		canvas.drawRect(x1, 0, x2, h, fillPaint);

		fillPaint.setColor(accentColor);
		canvas.drawRect(x2, 0, w, h, fillPaint);

		canvas.restoreToCount(save);
		canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, borderPaint);
	}
}
