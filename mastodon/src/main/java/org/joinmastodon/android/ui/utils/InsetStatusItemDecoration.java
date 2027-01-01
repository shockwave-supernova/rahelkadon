package org.joinmastodon.android.ui.utils;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.view.View;

import org.joinmastodon.android.R;
import org.joinmastodon.android.fragments.BaseStatusListFragment;
import org.joinmastodon.android.ui.displayitems.LinkCardStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.PollFooterStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.SpoilerStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.StatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.WarningFilteredStatusDisplayItem;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import me.grishka.appkit.utils.V;

public class InsetStatusItemDecoration extends RecyclerView.ItemDecoration{
	private final BaseStatusListFragment<?> listFragment;
	private final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);
	private final int bgColor;
	private final int borderColor;
	private final RectF rect=new RectF();
	private final Map<Integer, RecyclerView.ViewHolder> liveByPos=new HashMap<>();
	private final LinkedHashMap<String, InsetGroup> activeGroups=new LinkedHashMap<>();
	private int insetThreadDepth;

	private static final class InsetGroup{
		final String parentID;
		int minPos;
		int maxPos;
		float minTop;
		float maxBottom;
		int threadDepth;

		InsetGroup(String parentID, int pos, float top, float bottom, int threadDepth){
			this.parentID=parentID;
			this.minPos=pos;
			this.maxPos=pos;
			this.minTop=top;
			this.maxBottom=bottom;
			this.threadDepth=threadDepth;
		}
	}

	public InsetStatusItemDecoration(BaseStatusListFragment<?> listFragment){
		this.listFragment=listFragment;
		bgColor=UiUtils.getThemeColor(listFragment.getActivity(), R.attr.colorSurfaceCard);
		borderColor=UiUtils.getThemeColor(listFragment.getActivity(), R.attr.colorM3OutlineVariant);
	}

	private int resolveDisplayItemPosition(List<StatusDisplayItem> displayItems, StatusDisplayItem item, int adapterPos){
		if(adapterPos>=0 && adapterPos<displayItems.size() && displayItems.get(adapterPos)==item)
			return adapterPos;
		return displayItems.indexOf(item);
	}

	private boolean isLastInsetItem(List<StatusDisplayItem> displayItems, int pos){
		return pos<0 || pos>=displayItems.size()-1 || !displayItems.get(pos+1).inset;
	}

	private int getExtraBottomPadding(RecyclerView.ViewHolder holder, boolean isLastInInset){
		if(!isLastInInset)
			return 0;
		if(holder instanceof LinkCardStatusDisplayItem.Holder){
			return V.dp(8);
		}
		if(holder instanceof WarningFilteredStatusDisplayItem.Holder){
			return V.dp(4);
		}
		if(holder instanceof SpoilerStatusDisplayItem.Holder){
			return V.dp(16);
		}
		if(holder instanceof PollFooterStatusDisplayItem.Holder){
			return V.dp(8);
		}
		return 0;
	}

	private static boolean isViewRemoved(View child){
		return child.getLayoutParams() instanceof RecyclerView.LayoutParams lp && lp.isItemRemoved();
	}

	@Override
	public void onDraw(@NonNull Canvas c, @NonNull RecyclerView parent, @NonNull RecyclerView.State state){
		List<StatusDisplayItem> displayItems=listFragment.getDisplayItems();
		liveByPos.clear();
		activeGroups.clear();

		// 1. Collect only live, non-removed inset holders, deduplicating animateChange crossfade pairs.
		for(int i=0; i<parent.getChildCount(); i++){
			View child=parent.getChildAt(i);
			if(isViewRemoved(child))
				continue;
			RecyclerView.ViewHolder holder=parent.getChildViewHolder(child);
			int adapterPos=holder!=null ? holder.getAbsoluteAdapterPosition() : RecyclerView.NO_POSITION;
			if(holder==null || adapterPos==RecyclerView.NO_POSITION)
				continue;
			if(!(holder instanceof StatusDisplayItem.Holder<?> sdi))
				continue;
			StatusDisplayItem sdiItem=sdi.getItem();
			if(sdiItem==null || !sdiItem.inset)
				continue;
			int pos=resolveDisplayItemPosition(displayItems, sdiItem, adapterPos);
			if(pos<0 || pos>=displayItems.size())
				continue;
			RecyclerView.ViewHolder existing=liveByPos.get(pos);
			if(existing==null || child.getAlpha()>=existing.itemView.getAlpha()){
				liveByPos.put(pos, holder);
			}
		}

		// 2. Group live inset holders by parentID and compute unified visual bounds with translationY.
		for(Map.Entry<Integer, RecyclerView.ViewHolder> entry : liveByPos.entrySet()){
			int pos=entry.getKey();
			RecyclerView.ViewHolder holder=entry.getValue();
			StatusDisplayItem sdiItem=((StatusDisplayItem.Holder<?>) holder).getItem();
			View child=holder.itemView;
			boolean isLast=isLastInsetItem(displayItems, pos);
			int extraBottom=getExtraBottomPadding(holder, isLast);

			float ty=child.getTranslationY();
			float visualTop=child.getTop()+ty;
			if(holder instanceof WarningFilteredStatusDisplayItem.Holder)
				visualTop-=V.dp(4);
			float visualBottom=child.getBottom()+ty+extraBottom;

			String key=sdiItem.parentID!=null ? sdiItem.parentID : ("#"+pos);
			InsetGroup group=activeGroups.get(key);
			if(group==null){
				activeGroups.put(key, new InsetGroup(sdiItem.parentID, pos, visualTop, visualBottom, sdiItem.threadDepth));
			}else{
				group.minPos=Math.min(group.minPos, pos);
				group.maxPos=Math.max(group.maxPos, pos);
				group.minTop=Math.min(group.minTop, visualTop);
				group.maxBottom=Math.max(group.maxBottom, visualBottom);
			}
		}

		// 3. Draw exactly one seamless rounded card per inset group.
		int parentHeight=parent.getHeight();
		for(InsetGroup group : activeGroups.values()){
			float top=group.minTop;
			float bottom=group.maxBottom;
			if(group.minPos>0){
				StatusDisplayItem prev=displayItems.get(group.minPos-1);
				if(prev.inset && Objects.equals(prev.parentID, group.parentID)){
					top=Math.min(top, -V.dp(16));
				}
			}
			if(group.maxPos>=0 && group.maxPos<displayItems.size()-1){
				StatusDisplayItem next=displayItems.get(group.maxPos+1);
				if(next.inset && Objects.equals(next.parentID, group.parentID)){
					bottom=Math.max(bottom, parentHeight+V.dp(16));
				}
			}
			insetThreadDepth=group.threadDepth;
			rect.set(0f, top, parent.getWidth(), bottom);
			drawInsetBackground(parent, c);
			rect.setEmpty();
		}

		// Keep card bounds synced smoothly on every frame during expand/collapse animations.
		RecyclerView.ItemAnimator animator=parent.getItemAnimator();
		if(parent.isAnimating() || (animator!=null && animator.isRunning())){
			parent.postInvalidateOnAnimation();
		}
	}

	private void drawInsetBackground(RecyclerView list, Canvas c){
		int threadIndent=org.joinmastodon.android.GlobalUserPreferences.threadedReplies
				? ThreadBranchItemDecoration.getIndentPx(insetThreadDepth)
				: 0;
		boolean isRtl=list.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
		rect.left=V.dp(12)+(isRtl ? 0 : threadIndent);
		rect.right=list.getWidth()-V.dp(12)-(isRtl ? threadIndent : 0);
		if(rect.width()<=0f || rect.height()<=0f){
			insetThreadDepth=0;
			return;
		}
		float radius=V.dp(12);
		paint.setStyle(Paint.Style.FILL);
		paint.setColor(bgColor);
		c.drawRoundRect(rect, radius, radius, paint);
		paint.setStyle(Paint.Style.STROKE);
		paint.setStrokeWidth(V.dp(1));
		paint.setColor(borderColor);
		rect.inset(paint.getStrokeWidth()/2f, paint.getStrokeWidth()/2f);
		c.drawRoundRect(rect, radius, radius, paint);
		insetThreadDepth=0;
	}

	@Override
	public void getItemOffsets(@NonNull Rect outRect, @NonNull View view, @NonNull RecyclerView parent, @NonNull RecyclerView.State state){
		RecyclerView.ViewHolder holder=parent.getChildViewHolder(view);
		if(holder instanceof StatusDisplayItem.Holder<?> sdi){
			boolean inset=sdi.getItem().inset;
			if(inset){
				int pad=holder instanceof WarningFilteredStatusDisplayItem.Holder ? V.dp(16) : V.dp(12);
				outRect.left=pad;
				outRect.right=pad;
				int adapterPos=holder.getAbsoluteAdapterPosition();
				if(adapterPos==RecyclerView.NO_POSITION)
					adapterPos=parent.getChildAdapterPosition(view);
				List<StatusDisplayItem> displayItems=listFragment.getDisplayItems();
				int pos=resolveDisplayItemPosition(displayItems, sdi.getItem(), adapterPos);
				outRect.bottom=getExtraBottomPadding(holder, isLastInsetItem(displayItems, pos));
			}
		}
	}
}
