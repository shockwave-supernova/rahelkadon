package org.joinmastodon.android.ui.utils;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.fragments.BaseStatusListFragment;
import org.joinmastodon.android.ui.displayitems.StatusDisplayItem;

import java.util.List;

import me.grishka.appkit.utils.V;

public class ThreadBranchItemDecoration extends RecyclerView.ItemDecoration{
	public static final int MAX_VISUAL_DEPTH=5;
	public static final int INDENT_PER_LEVEL_DP=12;
	public static final float LINE_WIDTH_DP=1.75f;

	private static final int[] LIGHT_BRANCH_COLORS={
			0x735C6BC0,
			0x7326A69A,
			0x73D98B1C,
			0x73C85A6A,
			0x738E59A8,
			0x73428AC8
	};

	private static final int[] DARK_BRANCH_COLORS={
			0x807986CB,
			0x804DB6AC,
			0x80E8A84C,
			0x80D97373,
			0x80AE6EBD,
			0x8064A6DE
	};

	private final BaseStatusListFragment<?> listFragment;
	private final Paint linePaint=new Paint(Paint.ANTI_ALIAS_FLAG);

	public ThreadBranchItemDecoration(BaseStatusListFragment<?> listFragment){
		this.listFragment=listFragment;
		linePaint.setAntiAlias(true);
		linePaint.setStyle(Paint.Style.STROKE);
		linePaint.setStrokeWidth(V.dp(LINE_WIDTH_DP));
		linePaint.setStrokeCap(Paint.Cap.ROUND);
	}

	public static int getVisualDepth(int depth){
		return Math.min(Math.max(depth, 0), MAX_VISUAL_DEPTH);
	}

	public static int getIndentPx(int depth){
		return getVisualDepth(depth)*V.dp(INDENT_PER_LEVEL_DP);
	}

	private static boolean isUtilityItem(StatusDisplayItem item){
		if(item==null)
			return true;
		StatusDisplayItem.Type type=item.getType();
		return type==StatusDisplayItem.Type.DUMMY
				|| type==StatusDisplayItem.Type.GAP
				|| type==StatusDisplayItem.Type.SECTION_HEADER;
	}

	private static int findPreviousNonUtilityDepth(List<StatusDisplayItem> items, int fromPos){
		for(int p=fromPos-1; p>=0; p--){
			StatusDisplayItem it=items.get(p);
			if(!isUtilityItem(it) || it.threadDepth>0){
				return getVisualDepth(it.threadDepth);
			}
		}
		return 0;
	}

	private static int findNextNonUtilityDepth(List<StatusDisplayItem> items, int fromPos){
		int size=items.size();
		for(int p=fromPos+1; p<size; p++){
			StatusDisplayItem it=items.get(p);
			if(!isUtilityItem(it) || it.threadDepth>0){
				return getVisualDepth(it.threadDepth);
			}
		}
		return 0;
	}

	private static int resolveEffectiveDepth(List<StatusDisplayItem> items, int adapterPos, StatusDisplayItem item){
		if(item!=null && item.threadDepth>0){
			return getVisualDepth(item.threadDepth);
		}
		if((item==null || isUtilityItem(item)) && adapterPos>=0 && adapterPos<items.size()){
			int prev=findPreviousNonUtilityDepth(items, adapterPos);
			int next=findNextNonUtilityDepth(items, adapterPos);
			return Math.min(prev, next);
		}
		return 0;
	}

	@Override
	public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state){
		if(!GlobalUserPreferences.threadedReplies)
			return;
		RecyclerView.ViewHolder holder=parent.getChildViewHolder(view);
		if(holder instanceof StatusDisplayItem.Holder<?> sdi){
			StatusDisplayItem item=sdi.getItem();
			if(item!=null && item.threadDepth>0){
				int indent=getIndentPx(item.threadDepth);
				if(parent.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)
					outRect.right=indent;
				else
					outRect.left=indent;
			}
		}
	}

	@Override
	public void onDrawOver(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state){
		if(!GlobalUserPreferences.threadedReplies)
			return;
		List<StatusDisplayItem> displayItems=listFragment.getDisplayItems();
		if(displayItems==null || displayItems.isEmpty())
			return;

		int childCount=parent.getChildCount();
		if(childCount==0)
			return;

		int[] adapterPositions=new int[childCount];
		int[] depths=new int[childCount];
		float[] tops=new float[childCount];
		float[] bottoms=new float[childCount];
		int maxVisibleDepth=0;

		for(int i=0; i<childCount; i++){
			View child=parent.getChildAt(i);
			RecyclerView.ViewHolder holder=parent.getChildViewHolder(child);
			int pos=holder.getAbsoluteAdapterPosition();
			adapterPositions[i]=pos;
			tops[i]=child.getTop()+child.getTranslationY();
			bottoms[i]=child.getBottom()+child.getTranslationY();

			StatusDisplayItem item=(holder instanceof StatusDisplayItem.Holder<?> sdi) ? sdi.getItem() : null;
			if(item==null && pos>=0 && pos<displayItems.size()){
				item=displayItems.get(pos);
			}
			int d=resolveEffectiveDepth(displayItems, pos, item);
			depths[i]=d;
			if(d>maxVisibleDepth)
				maxVisibleDepth=d;
		}

		if(maxVisibleDepth==0)
			return;

		int[] palette=UiUtils.isDarkTheme() ? DARK_BRANCH_COLORS : LIGHT_BRANCH_COLORS;
		int indentStep=V.dp(INDENT_PER_LEVEL_DP);
		int baseOffset=V.dp(8);
		int capTrim=V.dp(4);
		boolean isRtl=parent.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;

		for(int level=0; level<maxVisibleDepth; level++){
			float x=isRtl
					? parent.getWidth()-baseOffset-level*indentStep
					: baseOffset+level*indentStep;
			linePaint.setColor(palette[level%palette.length]);

			int i=0;
			while(i<childCount){
				if(depths[i]<=level){
					i++;
					continue;
				}
				int runStart=i;
				while(i+1<childCount && depths[i+1]>level){
					i++;
				}
				int runEnd=i;

				int startPos=adapterPositions[runStart];
				boolean continuesAbove=(runStart==0 && startPos>0 && findPreviousNonUtilityDepth(displayItems, startPos)>level);
				float yTop=continuesAbove ? Math.min(tops[runStart], 0f) : tops[runStart]+capTrim;

				int endPos=adapterPositions[runEnd];
				boolean continuesBelow=(runEnd==childCount-1 && endPos>=0 && findNextNonUtilityDepth(displayItems, endPos)>level);
				float yBottom;
				if(continuesBelow){
					yBottom=Math.max(bottoms[runEnd], parent.getHeight());
				}else{
					yBottom=bottoms[runEnd]-capTrim;
				}

				if(yBottom>yTop){
					c.drawLine(x, yTop, x, yBottom, linePaint);
				}
				i++;
			}
		}
	}
}
