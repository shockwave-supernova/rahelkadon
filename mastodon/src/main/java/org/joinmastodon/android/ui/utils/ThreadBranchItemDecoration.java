package org.joinmastodon.android.ui.utils;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.fragments.BaseStatusListFragment;
import org.joinmastodon.android.ui.displayitems.StatusDisplayItem;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import me.grishka.appkit.utils.V;

public class ThreadBranchItemDecoration extends RecyclerView.ItemDecoration{
	public static final int MAX_VISUAL_DEPTH=5;
	public static final int INDENT_PER_LEVEL_DP=8;
	public static final float LINE_WIDTH_DP=1.5f;
	public static final long REVEAL_DURATION_MS=280L;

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
	private final Map<Integer, VisibleItem> liveByPos=new HashMap<>();
	private final List<VisibleItem> visibleItems=new ArrayList<>();
	private final Interpolator revealInterpolator=createRevealInterpolator();
	private boolean hasTriggeredReveal;
	private long revealStartTimeMs=-1L;

	private static final class VisibleItem{
		final int pos;
		final View child;
		final int depth;
		final float top;
		final float bottom;

		VisibleItem(int pos, View child, int depth, float top, float bottom){
			this.pos=pos;
			this.child=child;
			this.depth=depth;
			this.top=top;
			this.bottom=bottom;
		}
	}

	public ThreadBranchItemDecoration(BaseStatusListFragment<?> listFragment){
		this.listFragment=listFragment;
		linePaint.setAntiAlias(true);
		linePaint.setStyle(Paint.Style.STROKE);
		linePaint.setStrokeWidth(V.dp(LINE_WIDTH_DP));
		linePaint.setStrokeCap(Paint.Cap.ROUND);
	}

	public static Interpolator createRevealInterpolator(){
		return new PathInterpolator(0.4f, 0f, 0.2f, 1f);
	}

	public void animateLinesIn(){
		hasTriggeredReveal=true;
		if(GlobalUserPreferences.reduceMotion){
			revealStartTimeMs=-1L;
		}else{
			revealStartTimeMs=SystemClock.uptimeMillis();
		}
	}

	public void markRevealCompleted(){
		hasTriggeredReveal=true;
		revealStartTimeMs=-1L;
	}

	public static int getVisualDepth(int depth){
		return Math.min(Math.max(depth, 0), MAX_VISUAL_DEPTH);
	}

	public static int getIndentPx(int depth){
		return getVisualDepth(depth)*V.dp(INDENT_PER_LEVEL_DP);
	}

	private static boolean isViewRemoved(View child){
		return child.getLayoutParams() instanceof RecyclerView.LayoutParams lp && lp.isItemRemoved();
	}

	private static int resolveDisplayItemPosition(List<StatusDisplayItem> displayItems, StatusDisplayItem item, int adapterPos){
		if(displayItems==null || displayItems.isEmpty())
			return RecyclerView.NO_POSITION;
		if(adapterPos>=0 && adapterPos<displayItems.size() && (item==null || displayItems.get(adapterPos)==item))
			return adapterPos;
		if(item!=null)
			return displayItems.indexOf(item);
		return RecyclerView.NO_POSITION;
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
		for(int p=Math.min(fromPos-1, items.size()-1); p>=0; p--){
			StatusDisplayItem it=items.get(p);
			if(!isUtilityItem(it) || it.threadDepth>0){
				return getVisualDepth(it.threadDepth);
			}
		}
		return 0;
	}

	private static int findNextNonUtilityDepth(List<StatusDisplayItem> items, int fromPos){
		int size=items.size();
		for(int p=Math.max(fromPos+1, 0); p<size; p++){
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
		if(items!=null && (item==null || isUtilityItem(item)) && adapterPos>=0 && adapterPos<items.size()){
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
		if(!(holder instanceof StatusDisplayItem.Holder<?> sdi))
			return;
		List<StatusDisplayItem> displayItems=listFragment.getDisplayItems();
		int adapterPos=holder.getAbsoluteAdapterPosition();
		if(adapterPos==RecyclerView.NO_POSITION)
			adapterPos=parent.getChildAdapterPosition(view);
		StatusDisplayItem item=null;
		int pos=RecyclerView.NO_POSITION;
		if(displayItems!=null && adapterPos>=0 && adapterPos<displayItems.size()){
			item=displayItems.get(adapterPos);
			pos=adapterPos;
		}
		if(item==null){
			item=sdi.getItem();
			pos=resolveDisplayItemPosition(displayItems, item, adapterPos);
		}
		int depth=resolveEffectiveDepth(displayItems, pos, item);
		if(depth>0){
			int indent=getIndentPx(depth);
			if(parent.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL)
				outRect.right=indent;
			else
				outRect.left=indent;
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

		liveByPos.clear();
		visibleItems.clear();
		int maxVisibleDepth=0;

		for(int i=0; i<childCount; i++){
			View child=parent.getChildAt(i);
			if(isViewRemoved(child))
				continue;
			RecyclerView.ViewHolder holder=parent.getChildViewHolder(child);
			if(!(holder instanceof StatusDisplayItem.Holder<?> sdi))
				continue;
			StatusDisplayItem item=sdi.getItem();
			int adapterPos=holder.getAbsoluteAdapterPosition();
			int pos=resolveDisplayItemPosition(displayItems, item, adapterPos);
			if(pos<0 || pos>=displayItems.size())
				continue;
			if(item==null)
				item=displayItems.get(pos);

			VisibleItem existing=liveByPos.get(pos);
			if(existing!=null && child.getAlpha()<existing.child.getAlpha())
				continue;

			int d=resolveEffectiveDepth(displayItems, pos, item);
			float ty=child.getTranslationY();
			liveByPos.put(pos, new VisibleItem(pos, child, d, child.getTop()+ty, child.getBottom()+ty));
		}

		if(liveByPos.isEmpty())
			return;

		visibleItems.addAll(liveByPos.values());
		visibleItems.sort((a, b)->Integer.compare(a.pos, b.pos));

		int visibleCount=visibleItems.size();
		for(int i=0; i<visibleCount; i++){
			VisibleItem vi=visibleItems.get(i);
			if(vi.depth>maxVisibleDepth)
				maxVisibleDepth=vi.depth;
		}

		if(maxVisibleDepth==0)
			return;

		float revealProgress=1f;
		boolean revealing=false;
		if(!hasTriggeredReveal){
			hasTriggeredReveal=true;
			if(!GlobalUserPreferences.reduceMotion){
				revealStartTimeMs=SystemClock.uptimeMillis();
			}
		}
		if(revealStartTimeMs>=0L){
			if(GlobalUserPreferences.reduceMotion){
				revealStartTimeMs=-1L;
			}else{
				long elapsed=SystemClock.uptimeMillis()-revealStartTimeMs;
				if(elapsed<REVEAL_DURATION_MS){
					float fraction=Math.max(0f, Math.min(1f, elapsed/(float) REVEAL_DURATION_MS));
					revealProgress=revealInterpolator.getInterpolation(fraction);
					revealing=true;
				}else{
					revealStartTimeMs=-1L;
				}
			}
		}

		int[] palette=UiUtils.isDarkTheme() ? DARK_BRANCH_COLORS : LIGHT_BRANCH_COLORS;
		int indentStep=V.dp(INDENT_PER_LEVEL_DP);
		int baseOffset=V.dp(6);
		int capTrim=V.dp(4);
		boolean isRtl=parent.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;

		for(int level=0; level<maxVisibleDepth; level++){
			float finalOffset=baseOffset+level*indentStep;
			float animatedOffset=revealing ? finalOffset*revealProgress : finalOffset;
			float x=isRtl
					? parent.getWidth()-animatedOffset
					: animatedOffset;
			int baseColor=palette[level%palette.length];
			if(revealProgress<1f){
				int alpha=Math.round(Color.alpha(baseColor)*revealProgress);
				linePaint.setColor((baseColor & 0x00FFFFFF) | (alpha << 24));
			}else{
				linePaint.setColor(baseColor);
			}

			int i=0;
			while(i<visibleCount){
				if(visibleItems.get(i).depth<=level){
					i++;
					continue;
				}
				int runStart=i;
				while(i+1<visibleCount && visibleItems.get(i+1).depth>level){
					i++;
				}
				int runEnd=i;

				VisibleItem first=visibleItems.get(runStart);
				VisibleItem last=visibleItems.get(runEnd);

				boolean continuesAbove=(runStart==0 && first.pos>0 && findPreviousNonUtilityDepth(displayItems, first.pos)>level);
				float yTop=continuesAbove ? Math.min(first.top, 0f) : first.top+capTrim;

				boolean continuesBelow=(runEnd==visibleCount-1 && last.pos>=0 && findNextNonUtilityDepth(displayItems, last.pos)>level);
				float yBottom;
				if(continuesBelow){
					yBottom=Math.max(last.bottom, parent.getHeight());
				}else{
					yBottom=last.bottom-capTrim;
				}

				if(yBottom>yTop){
					c.drawLine(x, yTop, x, yBottom, linePaint);
				}
				i++;
			}
		}

		RecyclerView.ItemAnimator animator=parent.getItemAnimator();
		if(revealing || parent.isAnimating() || (animator!=null && animator.isRunning())){
			parent.postInvalidateOnAnimation();
		}
	}
}
