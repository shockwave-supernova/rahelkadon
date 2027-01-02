package org.joinmastodon.android.fragments;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewTreeObserver;
import android.view.WindowInsets;
import android.view.animation.Interpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.squareup.otto.Subscribe;

import org.joinmastodon.android.E;
import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.GlobalUserPreferences.AutoRevealMode;
import org.joinmastodon.android.R;
import org.joinmastodon.android.api.requests.statuses.GetStatusByID;
import org.joinmastodon.android.api.requests.statuses.GetStatusContext;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.events.StatusCountersUpdatedEvent;
import org.joinmastodon.android.events.StatusDisplaySettingsChangedEvent;
import org.joinmastodon.android.events.StatusMuteChangedEvent;
import org.joinmastodon.android.events.StatusUpdatedEvent;
import org.joinmastodon.android.model.Account;
import org.joinmastodon.android.model.FilterContext;
import org.joinmastodon.android.model.Status;
import org.joinmastodon.android.model.StatusContext;
import org.joinmastodon.android.ui.OutlineProviders;
import org.joinmastodon.android.ui.BetterItemAnimator;
import org.joinmastodon.android.ui.displayitems.ExtendedFooterStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.FooterStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.HeaderStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.ReblogOrReplyLineStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.SpoilerStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.StatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.TextStatusDisplayItem;
import org.joinmastodon.android.ui.displayitems.ThreadCollapsedBranchDisplayItem;
import org.joinmastodon.android.ui.displayitems.WarningFilteredStatusDisplayItem;
import org.joinmastodon.android.ui.text.HtmlParser;
import org.joinmastodon.android.ui.utils.ThreadBranchItemDecoration;
import org.joinmastodon.android.ui.utils.UiUtils;
import org.joinmastodon.android.utils.ObjectIdComparator;
import org.joinmastodon.android.utils.ProvidesAssistContent;
import org.parceler.Parcels;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

import me.grishka.appkit.api.APIRequest;
import me.grishka.appkit.api.Callback;
import me.grishka.appkit.api.ErrorResponse;
import me.grishka.appkit.Nav;
import me.grishka.appkit.api.SimpleCallback;
import me.grishka.appkit.imageloader.ViewImageLoader;
import me.grishka.appkit.imageloader.requests.UrlImageLoaderRequest;
import me.grishka.appkit.utils.V;

public class ThreadFragment extends StatusListFragment implements ProvidesAssistContent {
	public static final int MAX_VISUAL_DEPTH=ThreadBranchItemDecoration.MAX_VISUAL_DEPTH;

	protected Status mainStatus, updatedStatus, replyTo;
	private final HashMap<String, NeighborAncestryInfo> ancestryMap = new HashMap<>();
	private final Set<String> collapsedStatusIds = new HashSet<>();
	private final Set<String> ancestorIds = new HashSet<>();
	private final List<Status> rawAncestors = new ArrayList<>();
	private final List<Status> rawDescendants = new ArrayList<>();
	private final List<Status> rawFullThreadStatuses = new ArrayList<>();
	private final Map<String, ThreadNode> threadNodeMap = new HashMap<>();
	private final List<ThreadNode> orderedDescendantNodes = new ArrayList<>();
	private Status threadRootStatus;
	private boolean hasFullThreadTree;
	private boolean awaitingRootContext;
	private StatusContext result;
	private StatusContext pendingRootResult;
	private APIRequest<?> rootContextRequest;
	protected boolean contextInitiallyRendered, transitionFinished, preview;
	private FrameLayout replyContainer;
	private LinearLayout replyButton;
	private ImageView replyButtonAva;
	private TextView replyButtonText;
	private int lastBottomInset;
	private RecyclerView.ItemAnimator pendingItemAnimator;
	private View.OnLayoutChangeListener pendingRestoreLayoutListener;
	private ViewTreeObserver.OnPreDrawListener pendingRevealPreDrawListener;
	private final Set<View> activeRevealViews = new HashSet<>();
	private boolean hasPlayedInitialContextReveal;
	private RecyclerView.OnScrollListener userScrollListener;
	private boolean userHasScrolled;
	private ThreadBranchItemDecoration threadBranchItemDecoration;

	@Override
	public void onCreate(Bundle savedInstanceState){
		super.onCreate(savedInstanceState);
		setLayout(R.layout.fragment_thread);
		mainStatus=Parcels.unwrap(getArguments().getParcelable("status"));
		replyTo=Parcels.unwrap(getArguments().getParcelable("inReplyTo"));
		Account inReplyToAccount=Parcels.unwrap(getArguments().getParcelable("inReplyToAccount"));
		refreshing=contextInitiallyRendered=getArguments().getBoolean("refresh", false);
		if(inReplyToAccount!=null)
			knownAccounts.put(inReplyToAccount.id, inReplyToAccount);
		data.add(mainStatus);
		onAppendItems(Collections.singletonList(mainStatus));
		preview=mainStatus.preview;
		if(preview) setRefreshEnabled(false);
		setTitle(preview ? getString(R.string.sk_post_preview) : HtmlParser.parseCustomEmoji(getString(R.string.post_from_user, mainStatus.account.getDisplayName()), mainStatus.account.emojis));
		transitionFinished = getArguments().getBoolean("noTransition", false);

		E.register(this);
	}

	@Override
	public void onDestroyView(){
		if(list!=null && pendingRestoreLayoutListener!=null){
			list.removeOnLayoutChangeListener(pendingRestoreLayoutListener);
		}
		if(list!=null && pendingRevealPreDrawListener!=null){
			ViewTreeObserver vto=list.getViewTreeObserver();
			if(vto.isAlive()){
				vto.removeOnPreDrawListener(pendingRevealPreDrawListener);
			}
		}
		if(list!=null && userScrollListener!=null){
			list.removeOnScrollListener(userScrollListener);
		}
		if(list!=null){
			list.setRecyclerListener(null);
		}
		cancelAllRevealAnimations();
		pendingRestoreLayoutListener=null;
		pendingRevealPreDrawListener=null;
		userScrollListener=null;
		pendingItemAnimator=null;
		threadBranchItemDecoration=null;
		super.onDestroyView();
	}

	@Override
	protected void cancelLoading(){
		super.cancelLoading();
		cancelRootContextRequest();
	}

	private void cancelRootContextRequest(){
		if(rootContextRequest!=null){
			rootContextRequest.cancel();
			rootContextRequest=null;
		}
		awaitingRootContext=false;
	}

	@Override
	public void onDestroy(){
		cancelRootContextRequest();
		super.onDestroy();
		E.unregister(this);
	}

	@Subscribe
	public void onStatusMuteChanged(StatusMuteChangedEvent ev){
		for(Status s:data){
			s.getContentStatus().update(ev);
			AccountSessionManager.get(accountID).getCacheController().updateStatus(s);
			for(int i=0;i<list.getChildCount();i++){
				RecyclerView.ViewHolder holder=list.getChildViewHolder(list.getChildAt(i));
				if(holder instanceof HeaderStatusDisplayItem.Holder header && header.getItem().status==s.getContentStatus()){
					header.rebind();
				}
			}
		}
	}

	@Subscribe
	public void onStatusDisplaySettingsChanged(StatusDisplaySettingsChangedEvent ev){
		if(ev.accountID==null || ev.accountID.equals(accountID)){
			rebuildAllDisplayItems();
		}
	}

	@Override
	protected List<StatusDisplayItem> buildDisplayItems(Status s){
		List<StatusDisplayItem> items=super.buildDisplayItems(s);
		if(items.isEmpty())
			return items;

		Deque<Integer> deleteTheseItems = new ArrayDeque<>();

		List<StatusDisplayItem> itemsToModify =
				(items.get(0) instanceof WarningFilteredStatusDisplayItem warning)
						? warning.filteredItems
						: items;

		for(int i = 0; i < itemsToModify.size(); i++){
			StatusDisplayItem item = itemsToModify.get(i);
			NeighborAncestryInfo ancestryInfo = ancestryMap.get(s.id);
			if (ancestryInfo != null) {
				item.setAncestryInfo(
						ancestryInfo.descendantNeighbor != null,
						ancestryInfo.ancestoringNeighbor != null,
						s.id.equals(mainStatus.id),
						Optional.ofNullable(ancestryInfo.ancestoringNeighbor)
								.map(ancestor -> ancestor.id.equals(mainStatus.id))
								.orElse(false)
				);
			}

			if (item instanceof ReblogOrReplyLineStatusDisplayItem &&
					((!item.isDirectDescendant && item.hasAncestoringNeighbor)
							|| (s.id.equals(mainStatus.id) && s.reblog == null && !loaded))) {
				deleteTheseItems.addFirst(i);
			}

			if(s.id.equals(mainStatus.id)){
				if(item instanceof TextStatusDisplayItem text)
					text.textSelectable=true;
				else if(item instanceof FooterStatusDisplayItem footer)
					footer.hideCounts=true;
				else if(item instanceof SpoilerStatusDisplayItem spoiler){
					for(StatusDisplayItem subItem:spoiler.contentItems){
						if(subItem instanceof TextStatusDisplayItem text)
							text.textSelectable=true;
					}
				}
			}
		}

		for (int deleteThisItem : deleteTheseItems) itemsToModify.remove(deleteThisItem);
		if(s.id.equals(mainStatus.id)) {
			itemsToModify.add(itemsToModify.size()-1, new ExtendedFooterStatusDisplayItem(s.id, this, accountID, s.getContentStatus()));
		}

		ThreadNode node=null;
		if(isThreadedMode() && s.id!=null){
			if(hasFullThreadTree){
				if(threadRootStatus==null || !s.id.equals(threadRootStatus.id)){
					node=threadNodeMap.get(s.id);
				}
			}else if(!s.id.equals(mainStatus.id) && !ancestorIds.contains(s.id)){
				node=threadNodeMap.get(s.id);
			}
		}
		if(node!=null && node.depth>=1){
			applyThreadMetadata(items, node);
		}else{
			clearThreadMetadata(items);
		}
		return items;
	}

	private boolean isThreadedMode(){
		return GlobalUserPreferences.threadedReplies;
	}

	private void clearThreadMetadata(List<StatusDisplayItem> items){
		if(items==null)
			return;
		for(StatusDisplayItem item : items){
			item.threadDepth=0;
			if(item instanceof HeaderStatusDisplayItem header){
				header.hasCollapsibleBranch=false;
				header.branchCollapsed=false;
				header.onToggleBranchCollapse=null;
			}
			if(item instanceof SpoilerStatusDisplayItem spoiler){
				clearThreadMetadata(spoiler.contentItems);
			}else if(item instanceof WarningFilteredStatusDisplayItem warning){
				clearThreadMetadata(warning.filteredItems);
			}
		}
	}

	private void applyThreadMetadata(List<StatusDisplayItem> items, ThreadNode node){
		if(items==null || node==null || node.depth<1)
			return;
		boolean canCollapse=!node.childIds.isEmpty()
				&& node.totalDescendantCount>0
				&& !node.status.id.equals(mainStatus.id)
				&& !ancestorIds.contains(node.status.id);
		for(StatusDisplayItem item : items){
			item.threadDepth=node.depth;
			if(item instanceof HeaderStatusDisplayItem header){
				if(!header.inset && canCollapse){
					header.hasCollapsibleBranch=true;
					header.branchCollapsed=collapsedStatusIds.contains(node.status.id);
					header.onToggleBranchCollapse=()->toggleBranchCollapsed(node.status.id);
				}else{
					header.hasCollapsibleBranch=false;
					header.branchCollapsed=false;
					header.onToggleBranchCollapse=null;
				}
			}
			if(item instanceof SpoilerStatusDisplayItem spoiler){
				applyThreadMetadata(spoiler.contentItems, node);
			}else if(item instanceof WarningFilteredStatusDisplayItem warning){
				applyThreadMetadata(warning.filteredItems, node);
			}
		}
	}

	private void toggleBranchCollapsed(String statusId){
		if(statusId==null || statusId.equals(mainStatus.id) || ancestorIds.contains(statusId))
			return;
		ThreadNode node=threadNodeMap.get(statusId);
		if(node==null || node.depth<1 || node.childIds.isEmpty() || node.totalDescendantCount<=0)
			return;
		if(collapsedStatusIds.contains(statusId)){
			collapsedStatusIds.remove(statusId);
		}else{
			collapsedStatusIds.add(statusId);
		}
		rebuildThreadedDisplayItems(false);
	}

	private void rebuildDescendantTree(){
		threadNodeMap.clear();
		orderedDescendantNodes.clear();

		if(hasFullThreadTree && threadRootStatus!=null && threadRootStatus.id!=null){
			Map<String, Status> byId=new LinkedHashMap<>();
			for(Status s : rawFullThreadStatuses){
				if(s!=null && s.id!=null && !s.id.equals(threadRootStatus.id)){
					byId.put(s.id, s);
				}
			}
			if(mainStatus!=null && mainStatus.id!=null && !mainStatus.id.equals(threadRootStatus.id)){
				byId.put(mainStatus.id, mainStatus);
			}

			Map<String, List<Status>> childrenByParent=new HashMap<>();
			for(Status s : byId.values()){
				String parentId=s.inReplyToId;
				if(parentId==null || (!parentId.equals(threadRootStatus.id) && !byId.containsKey(parentId))){
					parentId=threadRootStatus.id;
				}
				childrenByParent.computeIfAbsent(parentId, k->new ArrayList<>()).add(s);
			}

			sortSiblingLists(childrenByParent);

			Set<String> visited=new HashSet<>();
			visited.add(threadRootStatus.id);
			ThreadNode rootNode=new ThreadNode(threadRootStatus, 0);
			threadNodeMap.put(threadRootStatus.id, rootNode);
			orderedDescendantNodes.add(rootNode);

			List<Status> directChildren=childrenByParent.get(threadRootStatus.id);
			if(directChildren!=null){
				for(Status child : directChildren){
					if(!visited.contains(child.id)){
						rootNode.childIds.add(child.id);
					}
				}
			}
			rootNode.totalDescendantCount=traverseDescendantTree(threadRootStatus.id, 1, childrenByParent, visited);

			for(Status s : byId.values()){
				if(!visited.contains(s.id)){
					traverseDescendantNode(s, 1, childrenByParent, visited);
				}
			}

			pruneCollapsedStatusIds();
			return;
		}

		if(rawDescendants.isEmpty()){
			collapsedStatusIds.clear();
			return;
		}

		Map<String, Status> byId=new LinkedHashMap<>();
		for(Status s : rawDescendants){
			if(s!=null && s.id!=null
					&& !s.id.equals(mainStatus.id)
					&& !ancestorIds.contains(s.id)){
				byId.put(s.id, s);
			}
		}

		Map<String, List<Status>> childrenByParent=new HashMap<>();
		for(Status s : byId.values()){
			String parentId=s.inReplyToId;
			if(parentId==null || !byId.containsKey(parentId)){
				parentId=mainStatus.id;
			}
			childrenByParent.computeIfAbsent(parentId, k->new ArrayList<>()).add(s);
		}

		sortSiblingLists(childrenByParent);

		Set<String> visited=new HashSet<>();
		traverseDescendantTree(mainStatus.id, 1, childrenByParent, visited);

		for(Status s : byId.values()){
			if(!visited.contains(s.id)){
				traverseDescendantNode(s, 1, childrenByParent, visited);
			}
		}

		pruneCollapsedStatusIds();
	}

	private void sortSiblingLists(Map<String, List<Status>> childrenByParent){
		for(List<Status> siblings : childrenByParent.values()){
			siblings.sort((a, b)->{
				if(a.createdAt!=null && b.createdAt!=null){
					int cmp=a.createdAt.compareTo(b.createdAt);
					if(cmp!=0)
						return cmp;
				}
				return ObjectIdComparator.INSTANCE.compare(a.id, b.id);
			});
		}
	}

	private void pruneCollapsedStatusIds(){
		collapsedStatusIds.removeIf(id->{
			if(id==null || id.equals(mainStatus.id) || ancestorIds.contains(id))
				return true;
			ThreadNode node=threadNodeMap.get(id);
			return node==null || node.depth<1 || node.childIds.isEmpty() || node.totalDescendantCount<=0;
		});
	}

	private int traverseDescendantTree(String parentId, int depth, Map<String, List<Status>> childrenByParent, Set<String> visited){
		List<Status> children=childrenByParent.get(parentId);
		if(children==null || children.isEmpty())
			return 0;
		int count=0;
		for(Status child : children){
			if(visited.contains(child.id))
				continue;
			count+=1+traverseDescendantNode(child, depth, childrenByParent, visited);
		}
		return count;
	}

	private int traverseDescendantNode(Status status, int depth, Map<String, List<Status>> childrenByParent, Set<String> visited){
		visited.add(status.id);
		ThreadNode node=new ThreadNode(status, depth);
		threadNodeMap.put(status.id, node);
		orderedDescendantNodes.add(node);

		List<Status> children=childrenByParent.get(status.id);
		if(children!=null){
			for(Status child : children){
				if(!visited.contains(child.id)){
					node.childIds.add(child.id);
				}
			}
		}

		int descendantsCount=traverseDescendantTree(status.id, depth+1, childrenByParent, visited);
		node.totalDescendantCount=descendantsCount;
		return descendantsCount;
	}

	private void scrollToMainStatus(int mainStartIndex, int topOffset){
		if(list==null || mainStartIndex<0 || mainStartIndex>=displayItems.size())
			return;
		RecyclerView.LayoutManager lm=list.getLayoutManager();
		if(lm instanceof LinearLayoutManager llm){
			llm.scrollToPositionWithOffset(mainStartIndex, topOffset);
		}else{
			list.scrollToPosition(mainStartIndex);
		}
	}

	private int getCurrentMainStatusTopOffset(){
		if(list==null || mainStatus==null || mainStatus.id==null)
			return 0;
		for(int i=0; i<list.getChildCount(); i++){
			View child=list.getChildAt(i);
			RecyclerView.ViewHolder holder=list.getChildViewHolder(child);
			if(holder instanceof StatusDisplayItem.Holder<?> itemHolder
					&& itemHolder.getItem()!=null
					&& mainStatus.id.equals(itemHolder.getItem().parentID)){
				int pos=holder.getAbsoluteAdapterPosition();
				if(pos!=RecyclerView.NO_POSITION
						&& pos<displayItems.size()
						&& !(displayItems.get(pos) instanceof ReblogOrReplyLineStatusDisplayItem)){
					if(pos==0
							|| !mainStatus.id.equals(displayItems.get(pos-1).parentID)
							|| displayItems.get(pos-1) instanceof ReblogOrReplyLineStatusDisplayItem){
						return Math.min(0, child.getTop()-list.getPaddingTop());
					}
				}
				break;
			}
		}
		return 0;
	}

	private void invalidateDecorationsSafely(){
		if(list==null)
			return;
		if(list.isComputingLayout() || list.isInLayout()){
			list.post(()->{
				if(list!=null && !list.isComputingLayout() && !list.isInLayout()){
					list.invalidateItemDecorations();
				}
			});
		}else{
			list.invalidateItemDecorations();
		}
	}

	private void clearRevealTransform(View v){
		if(v==null)
			return;
		v.setTranslationX(0f);
		v.setTranslationY(0f);
		v.setAlpha(1f);
		activeRevealViews.remove(v);
	}

	private void resetRevealViewState(View v){
		if(v==null)
			return;
		v.animate().setListener(null).cancel();
		clearRevealTransform(v);
	}

	private void cancelAllRevealAnimations(){
		if(activeRevealViews.isEmpty())
			return;
		for(View v : new ArrayList<>(activeRevealViews)){
			resetRevealViewState(v);
		}
		activeRevealViews.clear();
	}

	private void scheduleInitialContextReveal(){
		if(hasPlayedInitialContextReveal)
			return;
		hasPlayedInitialContextReveal=true;
		if(list==null || GlobalUserPreferences.reduceMotion){
			if(threadBranchItemDecoration!=null){
				threadBranchItemDecoration.markRevealCompleted();
			}
			return;
		}
		ViewTreeObserver vto=list.getViewTreeObserver();
		if(pendingRevealPreDrawListener!=null && vto.isAlive()){
			vto.removeOnPreDrawListener(pendingRevealPreDrawListener);
		}
		pendingRevealPreDrawListener=new ViewTreeObserver.OnPreDrawListener(){
			@Override
			public boolean onPreDraw(){
				if(list!=null){
					ViewTreeObserver observer=list.getViewTreeObserver();
					if(observer.isAlive()){
						observer.removeOnPreDrawListener(this);
					}
				}
				if(pendingRevealPreDrawListener==this){
					pendingRevealPreDrawListener=null;
				}
				if(list==null || list.getChildCount()==0){
					if(threadBranchItemDecoration!=null){
						threadBranchItemDecoration.markRevealCompleted();
					}
					return true;
				}

				boolean isRtl=list.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
				float dirSign=isRtl ? 1f : -1f;
				int mainStatusDepth=0;
				if(isThreadedMode() && mainStatus!=null && mainStatus.id!=null){
					ThreadNode mainNode=threadNodeMap.get(mainStatus.id);
					if(mainNode!=null && mainNode.depth>0){
						mainStatusDepth=mainNode.depth;
					}
				}
				int mainIndentPx=ThreadBranchItemDecoration.getIndentPx(mainStatusDepth);
				long duration=ThreadBranchItemDecoration.REVEAL_DURATION_MS;
				Interpolator interpolator=ThreadBranchItemDecoration.createRevealInterpolator();
				float subtleOffsetY=V.dp(8);

				for(int i=0; i<list.getChildCount(); i++){
					View child=list.getChildAt(i);
					RecyclerView.ViewHolder holder=list.getChildViewHolder(child);
					if(!(holder instanceof StatusDisplayItem.Holder<?> sdi))
						continue;
					int adapterPos=holder.getAbsoluteAdapterPosition();
					StatusDisplayItem item=(adapterPos>=0 && adapterPos<displayItems.size())
							? displayItems.get(adapterPos)
							: sdi.getItem();
					if(item==null)
						continue;

					boolean isMain=mainStatus!=null && mainStatus.id!=null && mainStatus.id.equals(item.parentID);
					if(isMain){
						if(mainIndentPx>0){
							resetRevealViewState(child);
							child.setTranslationX(dirSign*mainIndentPx);
							activeRevealViews.add(child);
							child.animate()
									.translationX(0f)
									.setDuration(duration)
									.setInterpolator(interpolator)
									.setListener(new AnimatorListenerAdapter(){
										@Override
										public void onAnimationEnd(Animator animation){
											child.animate().setListener(null);
											clearRevealTransform(child);
										}

										@Override
										public void onAnimationCancel(Animator animation){
											child.animate().setListener(null);
											clearRevealTransform(child);
										}
									})
									.start();
						}
					}else{
						resetRevealViewState(child);
						int itemIndentPx=isThreadedMode() ? ThreadBranchItemDecoration.getIndentPx(item.threadDepth) : 0;
						child.setAlpha(0f);
						if(itemIndentPx>0){
							child.setTranslationX(dirSign*itemIndentPx);
							child.setTranslationY(0f);
						}else{
							child.setTranslationX(0f);
							child.setTranslationY(subtleOffsetY);
						}
						activeRevealViews.add(child);
						child.animate()
								.alpha(1f)
								.translationX(0f)
								.translationY(0f)
								.setDuration(duration)
								.setInterpolator(interpolator)
								.setListener(new AnimatorListenerAdapter(){
									@Override
									public void onAnimationEnd(Animator animation){
										child.animate().setListener(null);
										clearRevealTransform(child);
									}

									@Override
									public void onAnimationCancel(Animator animation){
										child.animate().setListener(null);
										clearRevealTransform(child);
									}
								})
								.start();
					}
				}

				if(threadBranchItemDecoration!=null){
					threadBranchItemDecoration.animateLinesIn();
				}
				return true;
			}
		};
		if(vto.isAlive()){
			vto.addOnPreDrawListener(pendingRevealPreDrawListener);
		}
	}

	private void runWithoutItemAnimations(Runnable action){
		if(list==null){
			action.run();
			contextInitiallyRendered=true;
			maybeApplyMainStatus();
			return;
		}
		RecyclerView.ItemAnimator animatorToRestore=pendingItemAnimator!=null ? pendingItemAnimator : list.getItemAnimator();
		if(animatorToRestore!=null){
			pendingItemAnimator=animatorToRestore;
			animatorToRestore.endAnimations();
			list.setItemAnimator(null);
		}
		action.run();
		if(pendingItemAnimator==null){
			contextInitiallyRendered=true;
			maybeApplyMainStatus();
			return;
		}
		list.requestLayout();
		if(pendingRestoreLayoutListener!=null){
			list.removeOnLayoutChangeListener(pendingRestoreLayoutListener);
		}
		pendingRestoreLayoutListener=new View.OnLayoutChangeListener(){
			@Override
			public void onLayoutChange(View v, int left, int top, int right, int bottom,
					int oldLeft, int oldTop, int oldRight, int oldBottom){
				v.removeOnLayoutChangeListener(this);
				if(pendingRestoreLayoutListener==this)
					pendingRestoreLayoutListener=null;
				v.post(()->{
					invalidateDecorationsSafely();
					if(list!=null && pendingItemAnimator!=null && list.getItemAnimator()==null){
						list.setItemAnimator(pendingItemAnimator);
					}
					pendingItemAnimator=null;
					contextInitiallyRendered=true;
					maybeApplyMainStatus();
				});
			}
		};
		list.addOnLayoutChangeListener(pendingRestoreLayoutListener);
	}

	private static final class ScrollAnchor{
		final String parentID;
		final StatusDisplayItem.Type type;
		final int typeOccurrence;
		final int topOffset;

		ScrollAnchor(String parentID, StatusDisplayItem.Type type, int typeOccurrence, int topOffset){
			this.parentID=parentID;
			this.type=type;
			this.typeOccurrence=typeOccurrence;
			this.topOffset=topOffset;
		}
	}

	private ScrollAnchor captureScrollAnchor(){
		if(list==null || displayItems.isEmpty())
			return null;
		int paddingTop=list.getPaddingTop();
		for(int i=0; i<list.getChildCount(); i++){
			View child=list.getChildAt(i);
			RecyclerView.ViewHolder holder=list.getChildViewHolder(child);
			if(!(holder instanceof StatusDisplayItem.Holder<?> itemHolder))
				continue;
			int pos=holder.getAbsoluteAdapterPosition();
			StatusDisplayItem item=(pos>=0 && pos<displayItems.size()) ? displayItems.get(pos) : itemHolder.getItem();
			if(item==null || item.parentID==null)
				continue;
			int occurrence=0;
			if(pos>=0 && pos<displayItems.size()){
				for(int j=0; j<pos; j++){
					StatusDisplayItem prev=displayItems.get(j);
					if(item.parentID.equals(prev.parentID) && prev.getType()==item.getType()){
						occurrence++;
					}
				}
			}
			return new ScrollAnchor(item.parentID, item.getType(), occurrence, child.getTop()-paddingTop);
		}
		return null;
	}

	private void restoreScrollAnchor(ScrollAnchor anchor){
		if(anchor==null || list==null || displayItems.isEmpty())
			return;
		int seen=0;
		int targetPos=-1;
		int fallbackParentPos=-1;
		for(int i=0; i<displayItems.size(); i++){
			StatusDisplayItem item=displayItems.get(i);
			if(anchor.parentID.equals(item.parentID)){
				if(fallbackParentPos==-1)
					fallbackParentPos=i;
				if(item.getType()==anchor.type){
					if(seen==anchor.typeOccurrence){
						targetPos=i;
						break;
					}
					seen++;
				}
			}
		}
		if(targetPos==-1)
			targetPos=fallbackParentPos;
		if(targetPos>=0){
			scrollToMainStatus(targetPos, anchor.topOffset);
		}
	}

	private boolean isOnlyMainStatusDisplayed(){
		if(mainStatus==null || mainStatus.id==null || displayItems.isEmpty())
			return false;
		for(StatusDisplayItem item : displayItems){
			if(!mainStatus.id.equals(item.parentID))
				return false;
		}
		return true;
	}

	private void rebuildThreadedDisplayItems(boolean scrollToMain){
		rebuildThreadedDisplayItems(scrollToMain, false, 0);
	}

	private void rebuildThreadedDisplayItems(boolean scrollToMain, boolean incrementalInsert, int topOffset){
		if(hasFullThreadTree && threadRootStatus!=null){
			List<Status> visibleStatuses=new ArrayList<>();
			int collapsedAtDepth=Integer.MAX_VALUE;
			for(ThreadNode node : orderedDescendantNodes){
				if(node.depth>collapsedAtDepth){
					continue;
				}
				collapsedAtDepth=Integer.MAX_VALUE;
				visibleStatuses.add(node.status);
				if(collapsedStatusIds.contains(node.status.id) && node.totalDescendantCount>0){
					collapsedAtDepth=node.depth;
				}
			}

			ancestryMap.clear();
			for(NeighborAncestryInfo i : mapNeighborhoodAncestry(visibleStatuses)){
				ancestryMap.put(i.status.id, i);
			}

			data.clear();
			data.addAll(visibleStatuses);

			for(Status s : data){
				addAccountToKnown(s);
			}

			List<StatusDisplayItem> rebuiltItems=new ArrayList<>();
			int mainStartIndex=-1;
			for(Status s : visibleStatuses){
				if(s.id.equals(mainStatus.id)){
					mainStartIndex=rebuiltItems.size();
				}
				rebuiltItems.addAll(buildDisplayItems(s));
				if(collapsedStatusIds.contains(s.id)){
					ThreadNode node=threadNodeMap.get(s.id);
					if(node!=null && node.totalDescendantCount>0){
						rebuiltItems.add(new ThreadCollapsedBranchDisplayItem(
								s.id,
								this,
								node.totalDescendantCount,
								node.depth,
								()->toggleBranchCollapsed(s.id)
						));
					}
				}
			}

			loadRelationships(data.stream().map(Status::getAccountID).filter(Objects::nonNull).collect(Collectors.toSet()));

			displayItems.clear();
			displayItems.addAll(rebuiltItems);

			if(scrollToMain && !userHasScrolled && list!=null && list.hasFocus()){
				list.clearFocus();
			}
			if(adapter!=null){
				adapter.notifyDataSetChanged();
			}
			if(list!=null){
				invalidateDecorationsSafely();
				if(scrollToMain && !userHasScrolled && mainStartIndex>0){
					scrollToMainStatus(mainStartIndex, topOffset);
				}
			}
			return;
		}

		List<Status> visibleDescendants=new ArrayList<>();
		int collapsedAtDepth=Integer.MAX_VALUE;
		for(ThreadNode node : orderedDescendantNodes){
			if(node.depth>collapsedAtDepth){
				continue;
			}
			collapsedAtDepth=Integer.MAX_VALUE;
			visibleDescendants.add(node.status);
			if(collapsedStatusIds.contains(node.status.id) && node.totalDescendantCount>0){
				collapsedAtDepth=node.depth;
			}
		}

		StatusContext visibleContext=new StatusContext();
		visibleContext.ancestors=new ArrayList<>(rawAncestors);
		visibleContext.descendants=visibleDescendants;

		ancestryMap.clear();
		for(NeighborAncestryInfo i : mapNeighborhoodAncestry(mainStatus, visibleContext)){
			ancestryMap.put(i.status.id, i);
		}

		boolean canUpdateIncrementally=incrementalInsert
				&& adapter!=null
				&& isOnlyMainStatusDisplayed();

		data.clear();
		data.addAll(rawAncestors);
		data.add(mainStatus);
		data.addAll(visibleDescendants);

		for(Status s : data){
			addAccountToKnown(s);
		}

		List<StatusDisplayItem> ancestorItems=new ArrayList<>();
		for(Status ancestor : rawAncestors){
			ancestorItems.addAll(buildDisplayItems(ancestor));
		}

		List<StatusDisplayItem> descendantItems=new ArrayList<>();
		for(Status descendant : visibleDescendants){
			descendantItems.addAll(buildDisplayItems(descendant));
			if(collapsedStatusIds.contains(descendant.id)){
				ThreadNode node=threadNodeMap.get(descendant.id);
				if(node!=null && node.totalDescendantCount>0){
					descendantItems.add(new ThreadCollapsedBranchDisplayItem(
							descendant.id,
							this,
							node.totalDescendantCount,
							node.depth,
							()->toggleBranchCollapsed(descendant.id)
					));
				}
			}
		}

		int mainStartIndex=ancestorItems.size();
		loadRelationships(data.stream().map(Status::getAccountID).filter(Objects::nonNull).collect(Collectors.toSet()));

		if(canUpdateIncrementally){
			NeighborAncestryInfo mainAncestry=ancestryMap.get(mainStatus.id);
			if(mainAncestry!=null){
				boolean hasDescendant=mainAncestry.descendantNeighbor!=null;
				boolean hasAncestor=mainAncestry.ancestoringNeighbor!=null;
				for(StatusDisplayItem item : displayItems){
					item.setAncestryInfo(hasDescendant, hasAncestor, true, false);
				}
			}
			if(!rawAncestors.isEmpty() && !displayItems.isEmpty() && displayItems.get(0) instanceof ReblogOrReplyLineStatusDisplayItem){
				displayItems.remove(0);
				adapter.notifyItemRemoved(0);
			}
			int mainItemsCount=displayItems.size();
			if(!descendantItems.isEmpty()){
				int descStart=displayItems.size();
				displayItems.addAll(descendantItems);
				adapter.notifyItemRangeInserted(descStart, descendantItems.size());
			}
			if(!ancestorItems.isEmpty()){
				displayItems.addAll(0, ancestorItems);
				adapter.notifyItemRangeInserted(0, ancestorItems.size());
			}
			if(mainItemsCount>0){
				adapter.notifyItemRangeChanged(ancestorItems.size(), mainItemsCount);
			}
			if(list!=null){
				invalidateDecorationsSafely();
				if(scrollToMain && !userHasScrolled && mainStartIndex>0){
					scrollToMainStatus(mainStartIndex, topOffset);
				}
			}
			return;
		}

		displayItems.clear();
		displayItems.addAll(ancestorItems);

		List<StatusDisplayItem> mainItems=buildDisplayItems(mainStatus);
		if(!rawAncestors.isEmpty() && !mainItems.isEmpty() && mainItems.get(0) instanceof ReblogOrReplyLineStatusDisplayItem){
			mainItems.remove(0);
		}
		displayItems.addAll(mainItems);
		displayItems.addAll(descendantItems);

		if(scrollToMain && !userHasScrolled && list!=null && list.hasFocus()){
			list.clearFocus();
		}
		if(adapter!=null){
			adapter.notifyDataSetChanged();
		}
		if(list!=null){
			invalidateDecorationsSafely();
			if(scrollToMain && !userHasScrolled && mainStartIndex>0){
				scrollToMainStatus(mainStartIndex, topOffset);
			}
		}
	}

	@Override
	public void rebuildAllDisplayItems(){
		if(isThreadedMode() && (hasFullThreadTree || !rawAncestors.isEmpty() || !rawDescendants.isEmpty())){
			rebuildDescendantTree();
			rebuildThreadedDisplayItems(false);
			return;
		}
		super.rebuildAllDisplayItems();
		invalidateDecorationsSafely();
	}

	@Override
	public void onTransitionFinished() {
		transitionFinished = true;
		maybeApplyContext();
	}

	@Override
	protected void doLoadData(int offset, int count){
		cancelRootContextRequest();
		pendingRootResult=null;
		if(preview && replyTo==null){
			result=new StatusContext();
			result.descendants=Collections.emptyList();
			result.ancestors=Collections.emptyList();
			return;
		}
		if(refreshing && !preview) loadMainStatus();
		currentRequest=new GetStatusContext(preview ? replyTo.id : mainStatus.id)
				.setCallback(new SimpleCallback<>(this){
					@Override
					public void onSuccess(StatusContext result){
						if(preview){
							result.descendants=Collections.emptyList();
							result.ancestors.add(replyTo);
						}
						ThreadFragment.this.result = result;
						if(!preview && result.ancestors!=null && !result.ancestors.isEmpty()){
							Status root=result.ancestors.get(0);
							if(root!=null && root.id!=null && !root.id.equals(mainStatus.id)){
								if(isThreadedMode()){
									awaitingRootContext=true;
									loadFullThreadContext(root);
									return;
								}
								loadFullThreadContext(root);
							}
						}
						awaitingRootContext=false;
						maybeApplyContext();
					}
				})
				.exec(accountID);
	}

	private void loadFullThreadContext(Status root){
		if(rootContextRequest!=null){
			rootContextRequest.cancel();
			rootContextRequest=null;
		}
		GetStatusContext req=new GetStatusContext(root.id);
		rootContextRequest=req;
		req.setCallback(new Callback<>(){
			@Override
			public void onSuccess(StatusContext rootResult){
				if(rootContextRequest!=req)
					return;
				rootContextRequest=null;
				awaitingRootContext=false;
				if(getContext()==null)
					return;
				if(result!=null || !transitionFinished){
					pendingRootResult=rootResult;
					if(result!=null){
						maybeApplyContext();
					}
					return;
				}
				if(rootResult!=null){
					applyFullThreadContext(rootResult);
				}
			}

			@Override
			public void onError(ErrorResponse error){
				if(rootContextRequest!=req)
					return;
				rootContextRequest=null;
				awaitingRootContext=false;
				if(getContext()==null)
					return;
				if(result!=null){
					maybeApplyContext();
				}
			}
		}).exec(accountID);
	}

	private void mergeFullThreadStatuses(Status root, StatusContext rootResult, Map<String, Status> existingById){
		List<Status> rootAncestors=rootResult.ancestors!=null ? new ArrayList<>(rootResult.ancestors) : new ArrayList<>();
		List<Status> rootDescendants=rootResult.descendants!=null ? new ArrayList<>(rootResult.descendants) : new ArrayList<>();

		filterStatuses(rootAncestors);
		filterStatuses(rootDescendants);
		restoreStatusStates(rootAncestors, existingById);
		restoreStatusStates(rootDescendants, existingById);

		Map<String, Status> merged=new LinkedHashMap<>();
		for(Status s : rootAncestors){
			if(s!=null && s.id!=null && !s.id.equals(mainStatus.id)){
				merged.putIfAbsent(s.id, s);
				ancestorIds.add(s.id);
			}
		}
		if(root!=null && root.id!=null && !root.id.equals(mainStatus.id)){
			merged.putIfAbsent(root.id, root);
		}
		for(Status s : rawAncestors){
			if(s!=null && s.id!=null && !s.id.equals(mainStatus.id)){
				merged.putIfAbsent(s.id, s);
			}
		}
		if(mainStatus!=null && mainStatus.id!=null){
			merged.put(mainStatus.id, mainStatus);
		}
		for(Status s : rawDescendants){
			if(s!=null && s.id!=null && !s.id.equals(mainStatus.id)){
				merged.putIfAbsent(s.id, s);
			}
		}
		for(Status s : rootDescendants){
			if(s==null || s.id==null)
				continue;
			if(mainStatus!=null && s.id.equals(mainStatus.id)){
				if(mainStatus.inReplyToId==null && s.inReplyToId!=null)
					mainStatus.inReplyToId=s.inReplyToId;
				if(mainStatus.inReplyToAccountId==null && s.inReplyToAccountId!=null)
					mainStatus.inReplyToAccountId=s.inReplyToAccountId;
				continue;
			}
			merged.putIfAbsent(s.id, s);
		}

		Status resolvedRoot=root;
		if(!rootAncestors.isEmpty() && rootAncestors.get(0)!=null && rootAncestors.get(0).id!=null){
			resolvedRoot=rootAncestors.get(0);
		}
		threadRootStatus=resolvedRoot!=null ? merged.getOrDefault(resolvedRoot.id, resolvedRoot) : null;
		rawFullThreadStatuses.clear();
		rawFullThreadStatuses.addAll(merged.values());
		hasFullThreadTree=threadRootStatus!=null && threadRootStatus.id!=null;
	}

	private void applyFullThreadContext(StatusContext rootResult){
		if(getContext()==null || rootResult==null || rawAncestors.isEmpty())
			return;
		Status root=rawAncestors.get(0);
		if(root==null || root.id==null || root.id.equals(mainStatus.id))
			return;

		Map<String, Status> existingById=new HashMap<>(data.size()+rawAncestors.size()+rawDescendants.size()+rawFullThreadStatuses.size());
		for(Status s : data) if(s!=null && s.id!=null) existingById.put(s.id, s);
		for(Status s : rawAncestors) if(s!=null && s.id!=null) existingById.put(s.id, s);
		for(Status s : rawDescendants) if(s!=null && s.id!=null) existingById.put(s.id, s);
		for(Status s : rawFullThreadStatuses) if(s!=null && s.id!=null) existingById.put(s.id, s);

		mergeFullThreadStatuses(root, rootResult, existingById);
		if(!hasFullThreadTree)
			return;

		final boolean shouldScrollToMain=!userHasScrolled;
		final ScrollAnchor anchor=shouldScrollToMain ? null : captureScrollAnchor();

		if(isThreadedMode()){
			rebuildDescendantTree();
			runWithoutItemAnimations(()->{
				rebuildThreadedDisplayItems(shouldScrollToMain, false, 0);
				if(!shouldScrollToMain){
					restoreScrollAnchor(anchor);
				}
			});
			return;
		}

		rebuildDescendantTree();
		List<Status> orderedFlat=new ArrayList<>(orderedDescendantNodes.size());
		for(ThreadNode node : orderedDescendantNodes){
			orderedFlat.add(node.status);
		}
		if(orderedFlat.isEmpty())
			return;

		runWithoutItemAnimations(()->{
			ancestryMap.clear();
			for(NeighborAncestryInfo i : mapNeighborhoodAncestry(orderedFlat)){
				ancestryMap.put(i.status.id, i);
			}
			data.clear();
			data.addAll(orderedFlat);
			for(Status s : data){
				addAccountToKnown(s);
			}
			displayItems.clear();
			int mainStartIndex=-1;
			for(Status s : orderedFlat){
				if(s.id.equals(mainStatus.id)){
					mainStartIndex=displayItems.size();
				}
				displayItems.addAll(buildDisplayItems(s));
			}
			loadRelationships(data.stream().map(Status::getAccountID).filter(Objects::nonNull).collect(Collectors.toSet()));
			if(adapter!=null){
				adapter.notifyDataSetChanged();
			}
			invalidateDecorationsSafely();
			if(shouldScrollToMain && mainStartIndex>0){
				scrollToMainStatus(mainStartIndex, 0);
			}else if(!shouldScrollToMain){
				restoreScrollAnchor(anchor);
			}
		});
	}

	private void loadMainStatus() {
		new GetStatusByID(mainStatus.id)
				.setCallback(new Callback<>() {
					@Override
					public void onSuccess(Status status) {
						if (getContext() == null || status == null) return;
						updatedStatus = status;

						maybeApplyMainStatus();
					}

					@Override
					public void onError(ErrorResponse error) {}
				}).exec(accountID);
	}

	private void restoreStatusStates(List<Status> newData, Map<String, Status> oldData) {
		for (Status s : newData) {
			if (s == mainStatus) continue;
			Status oldStatus = oldData == null ? null : oldData.get(s.id);

			if (oldStatus != null) {
				s.spoilerRevealed = oldStatus.spoilerRevealed;
				s.sensitiveRevealed = oldStatus.sensitiveRevealed;
				s.filterRevealed = oldStatus.filterRevealed;
				s.textExpanded = oldStatus.textExpanded;
			}
			if (GlobalUserPreferences.autoRevealEqualSpoilers != AutoRevealMode.NEVER &&
					s.spoilerText != null){
				if (s.spoilerText.equals(mainStatus.spoilerText) ||
						(s.spoilerText.toLowerCase().startsWith("re: ") &&
								s.spoilerText.substring(4).equals(mainStatus.spoilerText))){
					if (GlobalUserPreferences.autoRevealEqualSpoilers == AutoRevealMode.DISCUSSIONS || Objects.equals(mainStatus.account.id, s.account.id)) {
						s.spoilerRevealed = mainStatus.spoilerRevealed;
					}
				}
			}
		}

	}
	protected void maybeApplyContext() {
		if (!transitionFinished || result == null || awaitingRootContext || getContext() == null) return;
		Map<String, Status> oldData = null;
		if(refreshing){
			oldData = new HashMap<>(data.size() + rawDescendants.size() + rawFullThreadStatuses.size());
			for (Status s : data) oldData.put(s.id, s);
			for (Status s : rawDescendants) oldData.put(s.id, s);
			for (Status s : rawFullThreadStatuses) oldData.put(s.id, s);
		}

		if (isInstanceAkkoma() && !isThreadedMode()) sortStatusContext(mainStatus, result);

		filterStatuses(result.descendants);
		filterStatuses(result.ancestors);
		restoreStatusStates(result.descendants, oldData);
		restoreStatusStates(result.ancestors, oldData);

		rawAncestors.clear();
		rawAncestors.addAll(result.ancestors);
		ancestorIds.clear();
		for(Status ancestor : rawAncestors){
			if(ancestor!=null && ancestor.id!=null)
				ancestorIds.add(ancestor.id);
		}
		rawDescendants.clear();
		rawDescendants.addAll(result.descendants);
		hasFullThreadTree=false;
		threadRootStatus=null;
		rawFullThreadStatuses.clear();

		final StatusContext contextResult=result;
		result=null;
		final StatusContext readyRootResult=pendingRootResult;
		pendingRootResult=null;
		final boolean wasRefreshing=refreshing;
		if(wasRefreshing){
			userHasScrolled=false;
		}
		final boolean shouldScrollToMain=!userHasScrolled;
		final int topOffset=(wasRefreshing || !shouldScrollToMain) ? 0 : getCurrentMainStatusTopOffset();

		if(readyRootResult!=null && !rawAncestors.isEmpty()){
			Status root=rawAncestors.get(0);
			if(root!=null && root.id!=null && !root.id.equals(mainStatus.id)){
				mergeFullThreadStatuses(root, readyRootResult, oldData);
			}
		}

		if(isThreadedMode()){
			rebuildDescendantTree();
			boolean hasNewContextItems=hasFullThreadTree || !rawAncestors.isEmpty() || !rawDescendants.isEmpty();
			runWithoutItemAnimations(()->{
				if(footerProgress!=null)
					footerProgress.setVisibility(View.GONE);
				rebuildThreadedDisplayItems(shouldScrollToMain, !wasRefreshing && !hasFullThreadTree, topOffset);
				if(!wasRefreshing && !hasPlayedInitialContextReveal && hasNewContextItems){
					scheduleInitialContextReveal();
				}else if(threadBranchItemDecoration!=null){
					threadBranchItemDecoration.markRevealCompleted();
				}
				dataLoaded();
				if(wasRefreshing){
					refreshDone();
				}
			});
			return;
		}

		if(hasFullThreadTree){
			rebuildDescendantTree();
			List<Status> orderedFlat=new ArrayList<>(orderedDescendantNodes.size());
			for(ThreadNode node : orderedDescendantNodes){
				orderedFlat.add(node.status);
			}
			runWithoutItemAnimations(()->{
				if(footerProgress!=null)
					footerProgress.setVisibility(View.GONE);
				ancestryMap.clear();
				for(NeighborAncestryInfo i : mapNeighborhoodAncestry(orderedFlat)){
					ancestryMap.put(i.status.id, i);
				}
				data.clear();
				data.addAll(orderedFlat);
				for(Status s : data){
					addAccountToKnown(s);
				}
				displayItems.clear();
				int mainStartIndex=-1;
				for(Status s : orderedFlat){
					if(s.id.equals(mainStatus.id)){
						mainStartIndex=displayItems.size();
					}
					displayItems.addAll(buildDisplayItems(s));
				}
				loadRelationships(data.stream().map(Status::getAccountID).filter(Objects::nonNull).collect(Collectors.toSet()));
				dataLoaded();
				if(wasRefreshing){
					refreshDone();
					if(list!=null && list.hasFocus())
						list.clearFocus();
				}
				if(adapter!=null){
					adapter.notifyDataSetChanged();
				}
				invalidateDecorationsSafely();
				if(shouldScrollToMain && mainStartIndex>0){
					scrollToMainStatus(mainStartIndex, topOffset);
				}
			});
			return;
		}

		runWithoutItemAnimations(()->{
			if(footerProgress!=null)
				footerProgress.setVisibility(View.GONE);

			if(wasRefreshing){
				data.clear();
				ancestryMap.clear();
				displayItems.clear();
				data.add(mainStatus);
				onAppendItems(Collections.singletonList(mainStatus));
			}

			for (NeighborAncestryInfo i : mapNeighborhoodAncestry(mainStatus, contextResult)) {
				ancestryMap.put(i.status.id, i);
			}

			data.addAll(contextResult.descendants);

			int prevCount=displayItems.size();
			onAppendItems(contextResult.descendants);

			int count=displayItems.size();
			if(!wasRefreshing)
				adapter.notifyItemRangeInserted(prevCount, count-prevCount);
			int prependedCount = prependItems(contextResult.ancestors, !wasRefreshing);
			if (prependedCount > 0 && displayItems.get(prependedCount) instanceof ReblogOrReplyLineStatusDisplayItem) {
				displayItems.remove(prependedCount);
				if(!wasRefreshing)
					adapter.notifyItemRemoved(prependedCount);
				count--;
			}

			dataLoaded();
			if(wasRefreshing){
				refreshDone();
				if(list!=null && list.hasFocus())
					list.clearFocus();
				adapter.notifyDataSetChanged();
			}
			int mainStartIndex=displayItems.size()-count;
			invalidateDecorationsSafely();
			if(shouldScrollToMain && mainStartIndex>0){
				scrollToMainStatus(mainStartIndex, topOffset);
			}
		});
	}
	protected Object maybeApplyMainStatus() {
		if (updatedStatus == null || !contextInitiallyRendered) return null;

		updatedStatus.filterRevealed = mainStatus.filterRevealed;
		updatedStatus.spoilerRevealed = mainStatus.spoilerRevealed;
		updatedStatus.sensitiveRevealed = mainStatus.sensitiveRevealed;
		updatedStatus.textExpanded = mainStatus.textExpanded;
		if(updatedStatus.quote!=null && mainStatus.quote!=null){
			updatedStatus.quote.filterRevealed = mainStatus.quote.filterRevealed;
			updatedStatus.quote.spoilerRevealed = mainStatus.quote.spoilerRevealed;
			updatedStatus.quote.sensitiveRevealed = mainStatus.quote.sensitiveRevealed;
			updatedStatus.quote.textExpanded = mainStatus.quote.textExpanded;
		}

		Object event;
		if (updatedStatus.editedAt != null &&
				(mainStatus.editedAt == null ||
						updatedStatus.editedAt.isAfter(mainStatus.editedAt))) {
			event = new StatusUpdatedEvent(updatedStatus);
		} else {
			event = new StatusCountersUpdatedEvent(updatedStatus);
		}

		mainStatus = updatedStatus;
		updatedStatus = null;
		for(int i=0; i<rawFullThreadStatuses.size(); i++){
			Status s=rawFullThreadStatuses.get(i);
			if(s!=null && mainStatus.id.equals(s.id)){
				rawFullThreadStatuses.set(i, mainStatus);
				break;
			}
		}
		E.post(event);
		return event;
	}

	public static List<NeighborAncestryInfo> mapNeighborhoodAncestry(Status mainStatus, StatusContext context) {
		List<Status> statuses = new ArrayList<>(context.ancestors);
		statuses.add(mainStatus);
		statuses.addAll(context.descendants);
		return mapNeighborhoodAncestry(statuses);
	}

	private static List<NeighborAncestryInfo> mapNeighborhoodAncestry(List<Status> statuses) {
		List<NeighborAncestryInfo> ancestry = new ArrayList<>();

		int count = statuses.size();
		for (int index = 0; index < count; index++) {
			Status current = statuses.get(index);
			ancestry.add(new NeighborAncestryInfo(
					current,

					Optional
							.ofNullable(count > index + 1 ? statuses.get(index + 1) : null)
							.filter(s -> current.id.equals(s.inReplyToId))
							.orElse(null),

					Optional.ofNullable(index > 0 ? ancestry.get(index - 1) : null)
							.filter(ancestor -> Optional.ofNullable(ancestor.descendantNeighbor)
									.map(ancestorsDescendant -> current.id.equals(ancestorsDescendant.id))
									.orElse(false))
							.map(a -> a.status)
							.orElse(null)
			));
		}

		return ancestry;
	}

	public static void sortStatusContext(Status mainStatus, StatusContext context) {
		List<String> threadIds=new ArrayList<>();
		threadIds.add(mainStatus.id);
		for(Status s:context.descendants){
			if(threadIds.contains(s.inReplyToId)){
				threadIds.add(s.id);
			}
		}
		threadIds.add(mainStatus.inReplyToId);
		for(int i=context.ancestors.size()-1; i >= 0; i--){
			Status s=context.ancestors.get(i);
			if(s.inReplyToId != null && threadIds.contains(s.id)){
				threadIds.add(s.inReplyToId);
			}
		}

		context.ancestors=context.ancestors.stream().filter(s -> threadIds.contains(s.id)).collect(Collectors.toList());
		context.descendants=getDescendantsOrdered(mainStatus.id,
				context.descendants.stream()
						.filter(s -> threadIds.contains(s.id))
						.collect(Collectors.toList()));
	}

	private static List<Status> getDescendantsOrdered(String id, List<Status> statuses){
		List<Status> out=new ArrayList<>();
		for(Status s:getDirectDescendants(id, statuses)){
			out.add(s);
			getDirectDescendants(s.id, statuses).forEach(d ->{
				out.add(d);
				out.addAll(getDescendantsOrdered(d.id, statuses));
			});
		}
		return out;
	}

	private static List<Status> getDirectDescendants(String id, List<Status> statuses){
		return statuses.stream()
				.filter(s -> id.equals(s.inReplyToId))
				.collect(Collectors.toList());
	}

	private void filterStatuses(List<Status> statuses){
		AccountSessionManager.get(accountID).filterStatuses(statuses, getFilterContext());
	}

	@Override
	protected void onShown(){
		super.onShown();
		if(!getArguments().getBoolean("noAutoLoad") && !loaded && !dataLoading){
			dataLoading=true;
			doLoadData();
		}
	}

	@Override
	public void onViewCreated(View view, Bundle savedInstanceState){
		super.onViewCreated(view, savedInstanceState);
		replyContainer=view.findViewById(R.id.reply_button_wrapper);
		replyButton=replyContainer.findViewById(R.id.reply_button);
		replyButtonText=replyButton.findViewById(R.id.reply_btn_text);
		replyButtonAva=replyButton.findViewById(R.id.avatar);
		replyButton.setOutlineProvider(OutlineProviders.roundedRect(20));
		replyButton.setClipToOutline(true);
		replyButtonText.setText(HtmlParser.parseCustomEmoji(getString(R.string.reply_to_user, mainStatus.account.displayName), mainStatus.account.emojis));
		UiUtils.loadCustomEmojiInTextView(replyButtonText);
		replyButtonAva.setOutlineProvider(OutlineProviders.OVAL);
		replyButtonAva.setClipToOutline(true);
		replyButton.setOnClickListener(v->openReply(mainStatus, accountID));
		replyButton.setOnLongClickListener(this::onReplyLongClick);
		Account self=AccountSessionManager.get(accountID).self;
		if(!TextUtils.isEmpty(self.avatar)){
			ViewImageLoader.loadWithoutAnimation(replyButtonAva, getContext().getDrawable(R.drawable.image_placeholder), new UrlImageLoaderRequest(self.avatar, V.dp(24), V.dp(24)));
		}
		UiUtils.loadCustomEmojiInTextView(toolbarTitleView);
		showContent();
		if(!loaded)
			footerProgress.setVisibility(View.VISIBLE);

		threadBranchItemDecoration=new ThreadBranchItemDecoration(this);
		if(loaded || hasPlayedInitialContextReveal){
			threadBranchItemDecoration.markRevealCompleted();
			hasPlayedInitialContextReveal=true;
		}
		list.setClipToPadding(false);
		list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), V.dp(12));
		list.addItemDecoration(threadBranchItemDecoration);
		list.setRecyclerListener(holder->{
			if(holder!=null && activeRevealViews.contains(holder.itemView)){
				resetRevealViewState(holder.itemView);
			}
		});
		userScrollListener=new RecyclerView.OnScrollListener(){
			@Override
			public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState){
				if(newState==RecyclerView.SCROLL_STATE_DRAGGING){
					userHasScrolled=true;
				}
			}
		};
		list.addOnScrollListener(userScrollListener);
		list.setItemAnimator(new BetterItemAnimator() {
			@Override
			public void onAnimationFinished(@NonNull RecyclerView.ViewHolder viewHolder) {
				super.onAnimationFinished(viewHolder);
				contextInitiallyRendered = true;

				maybeApplyMainStatus();
			}
		});
	}

	@Override
	protected boolean shouldSuppressDividerForDescendantNeighbor(){
		return false;
	}

	@Override
	protected boolean needTrailingDivider(RecyclerView.ViewHolder lastHolder){
		if(displayItems.isEmpty())
			return false;
		if(!(lastHolder instanceof StatusDisplayItem.Holder<?> sdi))
			return false;
		StatusDisplayItem item=sdi.getItem();
		if(item==null || item.getType()==StatusDisplayItem.Type.GAP)
			return false;
		int pos=lastHolder.getAbsoluteAdapterPosition();
		if(pos==RecyclerView.NO_POSITION || pos>=displayItems.size() || displayItems.get(pos)!=item){
			pos=displayItems.indexOf(item);
		}
		return pos==displayItems.size()-1;
	}

	@Override
	protected void drawDivider(View child, View bottomSibling, RecyclerView.ViewHolder holder, RecyclerView.ViewHolder siblingHolder, RecyclerView parent, Canvas c, Paint paint){
		if(isThreadedMode()){
			if(siblingHolder instanceof ThreadCollapsedBranchDisplayItem.Holder)
				return;
			int curDepth=(holder instanceof StatusDisplayItem.Holder<?> ih && ih.getItem()!=null) ? ih.getItem().threadDepth : 0;
			int nextDepth=(siblingHolder instanceof StatusDisplayItem.Holder<?> sh && sh.getItem()!=null) ? sh.getItem().threadDepth : 0;
			int minIndent=ThreadBranchItemDecoration.getIndentPx(Math.min(curDepth, nextDepth));
			if(minIndent>0){
				parent.getDecoratedBoundsWithMargins(child, tmpRect);
				tmpRect.offset(0, Math.round(child.getTranslationY()));
				float y=tmpRect.bottom-V.dp(.5f);
				paint.setAlpha(Math.round(255*child.getAlpha()));
				boolean isRtl=parent.getLayoutDirection()==View.LAYOUT_DIRECTION_RTL;
				float startX=isRtl ? 0 : minIndent;
				float endX=isRtl ? parent.getWidth()-minIndent : parent.getWidth();
				c.drawLine(startX, y, endX, y, paint);
				return;
			}
		}
		super.drawDivider(child, bottomSibling, holder, siblingHolder, parent, c, paint);
	}

	protected void onStatusCreated(Status status){
		if (status.inReplyToId == null) return;
		if(isThreadedMode()){
			boolean belongsToThread=mainStatus.id.equals(status.inReplyToId)
					|| (threadRootStatus!=null && threadRootStatus.id.equals(status.inReplyToId))
					|| getStatusByID(status.inReplyToId)!=null
					|| threadNodeMap.containsKey(status.inReplyToId);
			if(!belongsToThread)
				return;
			boolean alreadyInDescendants=false;
			for(Status existing : rawDescendants){
				if(existing!=null && status.id.equals(existing.id)){
					alreadyInDescendants=true;
					break;
				}
			}
			if(!alreadyInDescendants){
				rawDescendants.add(status);
			}
			if(hasFullThreadTree){
				boolean alreadyInFull=false;
				for(Status existing : rawFullThreadStatuses){
					if(existing!=null && status.id.equals(existing.id)){
						alreadyInFull=true;
						break;
					}
				}
				if(!alreadyInFull){
					rawFullThreadStatuses.add(status);
				}
			}
			collapsedStatusIds.remove(status.inReplyToId);
			rebuildDescendantTree();
			rebuildThreadedDisplayItems(false);
			return;
		}
		Status repliedToStatus = getStatusByID(status.inReplyToId);
		if (repliedToStatus == null) return;
		NeighborAncestryInfo ancestry = ancestryMap.get(repliedToStatus.id);

		int nextDisplayItemsIndex = -1, indexOfPreviousDisplayItem = -1;

		if (ancestry != null) for (int i = 0; i < displayItems.size(); i++) {
			StatusDisplayItem item = displayItems.get(i);
			if (repliedToStatus.id.equals(item.parentID)) {

				indexOfPreviousDisplayItem = i;
				item.hasDescendantNeighbor = true;
			} else if (indexOfPreviousDisplayItem >= 0 && nextDisplayItemsIndex == -1) {

				nextDisplayItemsIndex = i;

				if (ancestry.descendantNeighbor == null) break;
			}
			if (ancestry.descendantNeighbor != null && item.parentID.equals(ancestry.descendantNeighbor.id)) {

				item.hasAncestoringNeighbor = false;
			}
		}

		nextDisplayItemsIndex = nextDisplayItemsIndex >= 0 ? nextDisplayItemsIndex : displayItems.size();
		int nextDataIndex = data.indexOf(repliedToStatus) + 1;

		if (ancestry != null && ancestry.descendantNeighbor != null) {

			ancestryMap.get(ancestry.descendantNeighbor.id).ancestoringNeighbor = null;

			if (nextDataIndex < data.size() &&
					!(displayItems.get(nextDisplayItemsIndex) instanceof ReblogOrReplyLineStatusDisplayItem)) {
				Status nextStatus = data.get(nextDataIndex);
				if (!nextStatus.account.id.equals(repliedToStatus.account.id)) {

					displayItems.add(nextDisplayItemsIndex, StatusDisplayItem.buildReplyLine(
							this, nextStatus, accountID, nextStatus, repliedToStatus.account, false
					));
				}
			}
		}

		if (ancestry != null) ancestry.descendantNeighbor = status;

		ancestryMap.put(status.id, new NeighborAncestryInfo(status, null, repliedToStatus));
		displayItems.addAll(nextDisplayItemsIndex, buildDisplayItems(status));
		data.add(nextDataIndex, status);
		adapter.notifyDataSetChanged();
		invalidateDecorationsSafely();
	}

	public Status getMainStatus(){
		return mainStatus;
	}

	@Override
	public boolean isItemEnabled(String id){
		return mainStatus==null || mainStatus.id==null || !mainStatus.id.equals(id);
	}

	@Override
	public void onItemClick(String id){
		if(mainStatus!=null && mainStatus.id!=null && mainStatus.id.equals(id))
			return;
		super.onItemClick(id);
	}

	@Override
	public boolean wantsLightStatusBar(){
		return !UiUtils.isDarkTheme();
	}

	@Override
	public boolean wantsLightNavigationBar(){
		return !UiUtils.isDarkTheme();
	}

	@Override
	protected FilterContext getFilterContext() {
		return FilterContext.THREAD;
	}

	@Override
	public Uri getWebUri(Uri.Builder base) {
		return Uri.parse(mainStatus.url);
	}

	protected static class ThreadNode {
		final Status status;
		final int depth;
		final List<String> childIds = new ArrayList<>();
		int totalDescendantCount;

		ThreadNode(@NonNull Status status, int depth) {
			this.status = status;
			this.depth = depth;
		}
	}

	protected static class NeighborAncestryInfo {
		protected Status status, descendantNeighbor, ancestoringNeighbor;

		protected NeighborAncestryInfo(@NonNull Status status, Status descendantNeighbor, Status ancestoringNeighbor) {
			this.status = status;
			this.descendantNeighbor = descendantNeighbor;
			this.ancestoringNeighbor = ancestoringNeighbor;
		}

		@Override
		public boolean equals(Object o) {
			if (this == o) return true;
			if (o == null || getClass() != o.getClass()) return false;
			NeighborAncestryInfo that = (NeighborAncestryInfo) o;
			return status.equals(that.status)
					&& Objects.equals(descendantNeighbor, that.descendantNeighbor)
					&& Objects.equals(ancestoringNeighbor, that.ancestoringNeighbor);
		}

		@Override
		public int hashCode() {
			return Objects.hash(status, descendantNeighbor, ancestoringNeighbor);
		}
	}

	@Override
	protected void onErrorRetryClick(){
		if(preloadingFailed){
			preloadingFailed=false;
			V.setVisibilityAnimated(footerProgress, View.VISIBLE);
			V.setVisibilityAnimated(footerError, View.GONE);
			doLoadData();
			return;
		}
		super.onErrorRetryClick();
	}

	@Override
	protected boolean wantsOverlaySystemNavigation(){
		return false;
	}

	@Override
	public void onApplyWindowInsets(WindowInsets insets){
		lastBottomInset=insets.getSystemWindowInsetBottom();
		super.onApplyWindowInsets(UiUtils.applyBottomInsetToFixedView(replyContainer, insets));
		if(list!=null){
			list.setPadding(list.getPaddingLeft(), list.getPaddingTop(), list.getPaddingRight(), V.dp(12));
		}
	}

	private void openReply(Status status, String accountID){
		maybeShowPreReplySheet(status, ()->{
			Bundle args=new Bundle();
			args.putString("account", accountID);
			args.putParcelable("replyTo", Parcels.wrap(status));
			args.putBoolean("fromThreadFragment", true);
			Nav.go(getActivity(), ComposeFragment.class, args);
		});
	}
	private boolean onReplyLongClick(View v) {
		if(mainStatus.preview) return false;
		if (AccountSessionManager.getInstance().getLoggedInAccounts().size() < 2) return false;
		UiUtils.pickAccount(v.getContext(), accountID, R.string.sk_reply_as, R.drawable.ic_fluent_arrow_reply_28_regular, session -> {
			String pickedAccountID = session.getID();
				UiUtils.lookupStatus(v.getContext(), mainStatus, pickedAccountID, accountID, status -> {
				if (status == null) return;
				openReply(status, pickedAccountID);
			});
		}, null);
		return true;
	}

	public int getSnackbarOffset(){
		return replyContainer.getHeight()-lastBottomInset;
	}
}
