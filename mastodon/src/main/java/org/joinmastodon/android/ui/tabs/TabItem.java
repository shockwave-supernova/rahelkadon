package org.joinmastodon.android.ui.tabs;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.util.AttributeSet;
import android.view.View;

import org.joinmastodon.android.R;

public class TabItem extends View {

  public final CharSequence text;

  public final Drawable icon;

  public final int customLayout;

  public TabItem(Context context) {
    this(context, null);
  }

  public TabItem(Context context, AttributeSet attrs) {
    super(context, attrs);

    final TypedArray a =
        context.obtainStyledAttributes(attrs, R.styleable.TabItem);
    text = a.getText(R.styleable.TabItem_android_text);
    icon = a.getDrawable(R.styleable.TabItem_android_icon);
    customLayout = a.getResourceId(R.styleable.TabItem_android_layout, 0);
    a.recycle();
  }
}
