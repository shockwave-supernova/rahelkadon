package org.joinmastodon.android.fragments;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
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

import me.grishka.appkit.api.Callback;
import me.grishka.appkit.api.ErrorResponse;
import me.grishka.appkit.Nav;
import me.grishka.appkit.api.SimpleCallback;
import me.grishka.appkit.imageloader.ViewImageLoader;
import me.grishka.appkit.imageloader.requests.UrlImageLoaderRequest;
import me.grishka.appkit.utils.V;
import me.grishka.appkit.views.UsableRecyclerView;

public class ThreadFragment extends StatusListFragment implements ProvidesAssistContent {
	public static final int MAX_VISUAL_DEPTH=ThreadBranchItemDecoration.MAX_VISUAL_DEPTH;

	protected Status mainStatus, updatedStatus, replyTo;
	private final HashMap<String, NeighborAncestryInfo> ancestryMap = new HashMap<>();
	private final Set<String> collapsedStatusIds = new HashSet<>();
	private final Set<String> ancestorIds = new HashSet<>();
	private final List<Status> rawAncestors = new ArrayList<>();
	private final List<Status> rawDescendants = new ArrayList<>();
	private final Map<String, ThreadNode> threadNodeMap = new HashMap<>();
	private final List<ThreadNode> orderedDescendantNodes = new ArrayList<>();
	private StatusContext result;
	protected boolean contextInitiallyRendered, transitionFinished, preview;
	private FrameLayout replyContainer;
	private LinearLayout replyButton;
	private ImageView replyButtonAva;
	private TextView replyButtonText;
	private int lastBottomInset;
	private RecyclerView.ItemAnimator pendingItemAnimator;
	private View.OnLayoutChangeListener pendingRestoreLayoutListener;
	private View bottomSpacerView;
	private int currentBottomSpacerHeight;
	private RecyclerView.AdapterDataObserver bottomSpacerObserver;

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
		if(adapter!=null && bottomSpacerObserver!=null){
			adapter.unregisterAdapterDataObserver(bottomSpacerObserver);
		}
		pendingRestoreLayoutListener=null;
		pendingItemAnimator=null;
		bottomSpacerObserver=null;
		bottomSpacerView=null;
		currentBottomSpacerHeight=0;
		super.onDestroyView();
	}

	@Override
	public void onDestroy(){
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

	@Override
	protected List<StatusDisplayItem> buildDisplayItems(Status s){
		List<StatusDisplayItem> items=super.buildDisplayItems(s);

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
				deleteTheseItems.add(i);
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

		boolean isDescendant=isThreadedMode()
				&& s.id!=null
				&& !s.id.equals(mainStatus.id)
				&& !ancestorIds.contains(s.id);
		ThreadNode node=isDescendant ? threadNodeMap.get(s.id) : null;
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
		boolean canCollapse=!node.childIds.isEmpty() && node.totalDescendantCount>0;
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

		Set<String> visited=new HashSet<>();
		traverseDescendantTree(mainStatus.id, 1, childrenByParent, visited);

		for(Status s : byId.values()){
			if(!visited.contains(s.id)){
				traverseDescendantNode(s, 1, childrenByParent, visited);
			}
		}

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
				int pos=holder.getBindingAdapterPosition();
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
					updateBottomSpacerHeight(false);
					if(!rawAncestors.isEmpty() && list!=null && list.getLayoutManager() instanceof LinearLayoutManager llm){
						int mainIdx=getMainStatusStartIndex();
						if(mainIdx>0){
							View mainView=llm.findViewByPosition(mainIdx);
							if(mainView!=null && llm.getDecoratedTop(mainView)>list.getPaddingTop() && currentBottomSpacerHeight>0){
								scrollToMainStatus(mainIdx, 0);
							}
						}
					}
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

	private int getMainStatusStartIndex(){
		if(mainStatus==null || mainStatus.id==null)
			return -1;
		for(int i=0; i<displayItems.size(); i++){
			if(mainStatus.id.equals(displayItems.get(i).parentID))
				return i;
		}
		return -1;
	}

	private void setBottomSpacerHeight(int height){
		if(bottomSpacerView==null)
			return;
		int clamped=Math.max(0, height);
		boolean changed=currentBottomSpacerHeight!=clamped;
		ViewGroup.LayoutParams lp=bottomSpacerView.getLayoutParams();
		if(lp==null){
			bottomSpacerView.setMinimumHeight(clamped);
			bottomSpacerView.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, clamped));
			currentBottomSpacerHeight=clamped;
			if(list!=null && !list.isInLayout()){
				list.requestLayout();
			}
			return;
		}
		if(lp.height!=clamped || bottomSpacerView.getMinimumHeight()!=clamped){
			lp.height=clamped;
			bottomSpacerView.setMinimumHeight(clamped);
			bottomSpacerView.setLayoutParams(lp);
			changed=true;
		}
		currentBottomSpacerHeight=clamped;
		if(changed && list!=null && !list.isInLayout()){
			list.requestLayout();
		}
	}

	private void updateBottomSpacerHeight(boolean initialEstimate){
		if(bottomSpacerView==null || list==null)
			return;
		if(rawAncestors.isEmpty() || displayItems.isEmpty()){
			setBottomSpacerHeight(0);
			return;
		}
		int listHeight=list.getHeight()-list.getPaddingTop()-list.getPaddingBottom();
		if(listHeight<=0)
			return;
		if(initialEstimate){
			setBottomSpacerHeight(listHeight);
			return;
		}
		int mainStartIndex=getMainStatusStartIndex();
		if(mainStartIndex<=0){
			setBottomSpacerHeight(0);
			return;
		}
		RecyclerView.LayoutManager lm=list.getLayoutManager();
		if(!(lm instanceof LinearLayoutManager llm))
			return;
		int lastIndex=displayItems.size()-1;
		View mainView=llm.findViewByPosition(mainStartIndex);
		View lastView=llm.findViewByPosition(lastIndex);
		if(mainView!=null && lastView!=null){
			int mainTop=lm.getDecoratedTop(mainView);
			int lastBottom=lm.getDecoratedBottom(lastView);
			int tailHeight=Math.max(0, lastBottom-mainTop);
			setBottomSpacerHeight(Math.max(0, listHeight-tailHeight));
		}else if(mainView!=null){
			int mainTop=lm.getDecoratedTop(mainView);
			if(mainTop<=list.getPaddingTop()){
				setBottomSpacerHeight(0);
			}
		}else{
			int firstVisible=llm.findFirstVisibleItemPosition();
			if(firstVisible!=RecyclerView.NO_POSITION && firstVisible>mainStartIndex){
				setBottomSpacerHeight(0);
			}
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
			if(!descendantItems.isEmpty()){
				int descStart=displayItems.size();
				displayItems.addAll(descendantItems);
				adapter.notifyItemRangeInserted(descStart, descendantItems.size());
			}
			if(!ancestorItems.isEmpty()){
				displayItems.addAll(0, ancestorItems);
				adapter.notifyItemRangeInserted(0, ancestorItems.size());
			}
			if(list!=null){
				list.invalidateItemDecorations();
				if(scrollToMain && mainStartIndex>0){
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

		if(scrollToMain && list!=null && list.hasFocus()){
			list.clearFocus();
		}
		if(adapter!=null){
			adapter.notifyDataSetChanged();
		}
		if(list!=null){
			list.invalidateItemDecorations();
			if(scrollToMain && mainStartIndex>0){
				scrollToMainStatus(mainStartIndex, topOffset);
			}else if(!scrollToMain){
				list.post(()->updateBottomSpacerHeight(false));
			}
		}
	}

	@Override
	public void rebuildAllDisplayItems(){
		if(isThreadedMode() && (!rawAncestors.isEmpty() || !rawDescendants.isEmpty())){
			rebuildThreadedDisplayItems(false);
			return;
		}
		super.rebuildAllDisplayItems();
	}

	@Override
	public void onTransitionFinished() {
		transitionFinished = true;
		maybeApplyContext();
	}

	@Override
	protected void doLoadData(int offset, int count){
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
						maybeApplyContext();
					}
				})
				.exec(accountID);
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
		if (!transitionFinished || result == null || getContext() == null) return;
		Map<String, Status> oldData = null;
		if(refreshing){
			oldData = new HashMap<>(data.size() + rawDescendants.size());
			for (Status s : data) oldData.put(s.id, s);
			for (Status s : rawDescendants) oldData.put(s.id, s);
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

		final StatusContext contextResult=result;
		result=null;
		final boolean wasRefreshing=refreshing;
		final int topOffset=wasRefreshing ? 0 : getCurrentMainStatusTopOffset();

		if(isThreadedMode()){
			rebuildDescendantTree();
			runWithoutItemAnimations(()->{
				if(footerProgress!=null)
					footerProgress.setVisibility(View.GONE);
				updateBottomSpacerHeight(true);
				rebuildThreadedDisplayItems(true, !wasRefreshing, topOffset);
				dataLoaded();
				if(wasRefreshing){
					refreshDone();
				}
			});
			return;
		}

		runWithoutItemAnimations(()->{
			if(footerProgress!=null)
				footerProgress.setVisibility(View.GONE);
			updateBottomSpacerHeight(true);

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
			if(mainStartIndex>0){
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
		E.post(event);
		return event;
	}

	public static List<NeighborAncestryInfo> mapNeighborhoodAncestry(Status mainStatus, StatusContext context) {
		List<NeighborAncestryInfo> ancestry = new ArrayList<>();

		List<Status> statuses = new ArrayList<>(context.ancestors);
		statuses.add(mainStatus);
		statuses.addAll(context.descendants);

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

		list.addItemDecoration(new ThreadBranchItemDecoration(this));
		bottomSpacerView=new View(getActivity());
		bottomSpacerView.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
		if(list instanceof UsableRecyclerView usableList){
			usableList.addFooterView(bottomSpacerView);
			bottomSpacerView.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
			RecyclerView.Adapter<?> realAdapter=usableList.getRealAdapter();
			if(realAdapter!=null){
				realAdapter.notifyDataSetChanged();
			}
		}
		list.addOnLayoutChangeListener((v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom)->{
			if((bottom-top)!=(oldBottom-oldTop)){
				v.post(()->updateBottomSpacerHeight(false));
			}
		});
		if(adapter!=null){
			bottomSpacerObserver=new RecyclerView.AdapterDataObserver(){
				private void scheduleUpdate(){
					if(loaded && !rawAncestors.isEmpty() && pendingItemAnimator==null && list!=null){
						list.post(()->updateBottomSpacerHeight(false));
					}
				}

				@Override
				public void onChanged(){
					scheduleUpdate();
				}

				@Override
				public void onItemRangeChanged(int positionStart, int itemCount){
					scheduleUpdate();
				}

				@Override
				public void onItemRangeInserted(int positionStart, int itemCount){
					scheduleUpdate();
				}

				@Override
				public void onItemRangeRemoved(int positionStart, int itemCount){
					scheduleUpdate();
				}
			};
			adapter.registerAdapterDataObserver(bottomSpacerObserver);
		}
		if(loaded && !rawAncestors.isEmpty()){
			list.post(()->updateBottomSpacerHeight(false));
		}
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
					|| getStatusByID(status.inReplyToId)!=null
					|| threadNodeMap.containsKey(status.inReplyToId);
			if(!belongsToThread)
				return;
			rawDescendants.add(status);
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
		if(list!=null){
			list.post(()->updateBottomSpacerHeight(false));
		}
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
	public void onApplyWindowInsets(WindowInsets insets){
		lastBottomInset=insets.getSystemWindowInsetBottom();
		super.onApplyWindowInsets(UiUtils.applyBottomInsetToFixedView(replyContainer, insets));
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
