package org.joinmastodon.android.fragments.account_list;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.Animatable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.R;
import org.joinmastodon.android.api.MastodonAPIRequest;
import org.joinmastodon.android.api.requests.accounts.GetAccountFollowers;
import org.joinmastodon.android.api.requests.accounts.GetAccountFollowing;
import org.joinmastodon.android.api.requests.accounts.RemoveFollower;
import org.joinmastodon.android.api.requests.accounts.SetAccountFollowed;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.fragments.HasAccountID;
import org.joinmastodon.android.fragments.MastodonRecyclerFragment;
import org.joinmastodon.android.fragments.MastodonToolbarFragment;
import org.joinmastodon.android.fragments.ProfileFragment;
import org.joinmastodon.android.model.Account;
import org.joinmastodon.android.model.HeaderPaginationList;
import org.joinmastodon.android.model.Relationship;
import org.joinmastodon.android.ui.DividerItemDecoration;
import org.joinmastodon.android.ui.M3AlertDialogBuilder;
import org.joinmastodon.android.ui.OutlineProviders;
import org.joinmastodon.android.ui.text.HtmlParser;
import org.joinmastodon.android.ui.utils.CustomEmojiHelper;
import org.joinmastodon.android.ui.utils.UiUtils;
import org.joinmastodon.android.utils.ElevationOnScrollListener;
import org.parceler.Parcels;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import me.grishka.appkit.Nav;
import me.grishka.appkit.api.APIRequest;
import me.grishka.appkit.api.Callback;
import me.grishka.appkit.api.ErrorResponse;
import me.grishka.appkit.imageloader.ImageLoaderRecyclerAdapter;
import me.grishka.appkit.imageloader.ImageLoaderViewHolder;
import me.grishka.appkit.imageloader.ListImageLoaderWrapper;
import me.grishka.appkit.imageloader.RecyclerViewDelegate;
import me.grishka.appkit.imageloader.requests.ImageLoaderRequest;
import me.grishka.appkit.imageloader.requests.UrlImageLoaderRequest;
import me.grishka.appkit.utils.BindableViewHolder;
import me.grishka.appkit.utils.V;
import me.grishka.appkit.views.FragmentRootLinearLayout;
import me.grishka.appkit.views.UsableRecyclerView;

public class AccountRelationshipsFragment extends MastodonToolbarFragment implements HasAccountID{
	private static final int PAGE_LIMIT=80;
	private static final int MAX_ACCOUNTS_PER_LIST=2000;
	private static final long INACTIVE_DAYS_THRESHOLD=30;
	private static final long BULK_ACTION_DELAY_MS=120;

	private enum RelationFilter{ FOLLOWING, FOLLOWERS, MUTUAL }
	private enum StatusFilter{ ALL, ACTIVE, MOVED }
	private enum ActivityFilter{ ALL, INACTIVE }
	private enum SortOrder{ NEWEST_FIRST, MOST_ACTIVE }

	private String accountID;
	private String selfUserID;

	private SwipeRefreshLayout refreshLayout;
	private UsableRecyclerView list;
	private LinearLayout loadingWrap, errorWrap;
	private TextView loadingText, errorText;
	private View bulkBarWrap;
	private CheckBox selectAllCheckbox;
	private TextView selectedCountView;
	private Button bulkActionBtn;
	private ListImageLoaderWrapper imgLoader;
	private RelationshipsAdapter adapter;
	private ElevationOnScrollListener elevationOnScrollListener;

	private final List<RelationshipItem> followingList=new ArrayList<>();
	private final List<RelationshipItem> followersList=new ArrayList<>();
	private final Set<String> followingIds=new HashSet<>();
	private final Set<String> followerIds=new HashSet<>();
	private final List<RelationshipItem> filteredList=new ArrayList<>();
	private final Set<String> selectedIds=new LinkedHashSet<>();

	private RelationFilter relationFilter=RelationFilter.FOLLOWING;
	private StatusFilter statusFilter=StatusFilter.ALL;
	private ActivityFilter activityFilter=ActivityFilter.ALL;
	private SortOrder sortOrder=SortOrder.NEWEST_FIRST;
	private boolean filtersExpanded=true;

	private boolean hasLoadedOnce;
	private boolean loadingFollowing, loadingFollowers;
	private boolean followingFailed, followersFailed;
	private int loadGeneration;

	private final List<APIRequest<?>> activeRequests=new ArrayList<>();
	private final Handler mainHandler=new Handler(Looper.getMainLooper());
	private boolean bulkActionCancelled;
	private AlertDialog bulkProgressDialog;

	private ColorStateList checkboxTint;
	private ColorDrawable avatarPlaceholder;

	@Override
	public void onCreate(Bundle savedInstanceState){
		super.onCreate(savedInstanceState);
		if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.N)
			setRetainInstance(true);
		accountID=getArguments().getString("account");
		AccountSession session=AccountSessionManager.get(accountID);
		selfUserID=session.self.id;
		setTitle(R.string.ra_follows_and_followers);
	}

	@Override
	public void onDestroy(){
		super.onDestroy();
		cancelAllRequests();
		bulkActionCancelled=true;
		mainHandler.removeCallbacksAndMessages(null);
		if(bulkProgressDialog!=null && bulkProgressDialog.isShowing()){
			bulkProgressDialog.dismiss();
			bulkProgressDialog=null;
		}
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
	public String getAccountID(){
		return accountID;
	}

	@Override
	public View onCreateContentView(LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState){
		View view=inflater.inflate(R.layout.fragment_account_relationships, container, false);
		refreshLayout=view.findViewById(R.id.refresh_layout);
		list=view.findViewById(R.id.list);
		loadingWrap=view.findViewById(R.id.loading_wrap);
		loadingText=view.findViewById(R.id.loading_text);
		errorWrap=view.findViewById(R.id.error_wrap);
		errorText=view.findViewById(R.id.error_text);
		bulkBarWrap=view.findViewById(R.id.bulk_bar_wrap);
		selectAllCheckbox=view.findViewById(R.id.checkbox_select_all);
		selectedCountView=view.findViewById(R.id.selected_count);
		bulkActionBtn=view.findViewById(R.id.btn_bulk_action);
		Button retryBtn=view.findViewById(R.id.retry_btn);
		retryBtn.setOnClickListener(v->startFullLoad(false));

		MastodonRecyclerFragment.setRefreshLayoutColors(refreshLayout);
		refreshLayout.setOnRefreshListener(()->startFullLoad(true));

		Context ctx=getActivity();
		checkboxTint=new ColorStateList(
				new int[][]{
						new int[]{android.R.attr.state_checked},
						new int[]{}
				},
				new int[]{
						UiUtils.getThemeColor(ctx, R.attr.colorM3Primary),
						UiUtils.getThemeColor(ctx, R.attr.colorM3OnSurfaceVariant)
				}
		);
		selectAllCheckbox.setButtonTintList(checkboxTint);
		selectAllCheckbox.setOnClickListener(v->toggleSelectAll(selectAllCheckbox.isChecked()));
		bulkActionBtn.setOnClickListener(v->confirmBulkAction());
		avatarPlaceholder=new ColorDrawable(UiUtils.getThemeColor(ctx, R.attr.colorM3SurfaceVariant));

		list.setLayoutManager(new LinearLayoutManager(ctx));
		list.addItemDecoration(new DividerItemDecoration(ctx, R.attr.colorM3OutlineVariant, 0.5f, 16, 16,
				vh->vh instanceof AccountRowHolder));
		imgLoader=new ListImageLoaderWrapper(ctx, list, new RecyclerViewDelegate(list), null);
		adapter=new RelationshipsAdapter();
		list.setAdapter(adapter);

		return view;
	}

	@Override
	public void onViewCreated(View view, Bundle savedInstanceState){
		super.onViewCreated(view, savedInstanceState);
		if(view instanceof FragmentRootLinearLayout root && getToolbar()!=null){
			elevationOnScrollListener=new ElevationOnScrollListener(root, getToolbar());
			list.addOnScrollListener(elevationOnScrollListener);
		}
		if(!hasLoadedOnce && !loadingFollowing && !loadingFollowers){
			startFullLoad(false);
		}else{
			updateVisibilityStates();
			applyFiltersAndSort();
		}
	}

	@Override
	public void onApplyWindowInsets(WindowInsets insets){
		if(list!=null){
			if(Build.VERSION.SDK_INT>=29 && insets.getTappableElementInsets().bottom==0){
				list.setPadding(0, 0, 0, V.dp(16)+insets.getSystemWindowInsetBottom());
				insets=insets.inset(0, 0, 0, insets.getSystemWindowInsetBottom());
			}else{
				list.setPadding(0, 0, 0, V.dp(16));
			}
		}
		super.onApplyWindowInsets(insets);
	}

	private void cancelAllRequests(){
		for(APIRequest<?> req : activeRequests){
			req.cancel();
		}
		activeRequests.clear();
	}

	private void startFullLoad(boolean isPullToRefresh){
		cancelAllRequests();
		loadGeneration++;
		final int gen=loadGeneration;

		followingList.clear();
		followersList.clear();
		followingIds.clear();
		followerIds.clear();
		selectedIds.clear();

		loadingFollowing=true;
		loadingFollowers=true;
		followingFailed=false;
		followersFailed=false;

		if(!isPullToRefresh){
			refreshLayout.setRefreshing(false);
		}
		updateVisibilityStates();
		updateLoadingProgressText();

		fetchFollowingPage(gen, null, new HashSet<>());
		fetchFollowersPage(gen, null, new HashSet<>());
	}

	private void fetchFollowingPage(int gen, String maxID, Set<String> seenMaxIDs){
		GetAccountFollowing req=new GetAccountFollowing(selfUserID, maxID, PAGE_LIMIT);
		activeRequests.add(req);
		req.setCallback(new Callback<>(){
			@Override
			public void onSuccess(HeaderPaginationList<Account> result){
				activeRequests.remove(req);
				if(gen!=loadGeneration || getActivity()==null)
					return;
				AccountSession session=AccountSessionManager.get(accountID);
				for(Account acc : result){
					if(followingList.size()>=MAX_ACCOUNTS_PER_LIST)
						break;
					if(acc==null || TextUtils.isEmpty(acc.id))
						continue;
					if(followingIds.add(acc.id)){
						followingList.add(new RelationshipItem(acc, followingList.size(), session));
					}
				}
				updateLoadingProgressText();
				String nextMaxID=result.getNextPageMaxID();
				if(!result.isEmpty()
						&& followingList.size()<MAX_ACCOUNTS_PER_LIST
						&& !TextUtils.isEmpty(nextMaxID)
						&& seenMaxIDs.add(nextMaxID)){
					fetchFollowingPage(gen, nextMaxID, seenMaxIDs);
				}else{
					loadingFollowing=false;
					onHalfLoadFinished(gen);
				}
			}

			@Override
			public void onError(ErrorResponse error){
				activeRequests.remove(req);
				if(gen!=loadGeneration || getActivity()==null)
					return;
				followingFailed=true;
				loadingFollowing=false;
				onHalfLoadFinished(gen);
			}
		}).exec(accountID);
	}

	private void fetchFollowersPage(int gen, String maxID, Set<String> seenMaxIDs){
		GetAccountFollowers req=new GetAccountFollowers(selfUserID, maxID, PAGE_LIMIT);
		activeRequests.add(req);
		req.setCallback(new Callback<>(){
			@Override
			public void onSuccess(HeaderPaginationList<Account> result){
				activeRequests.remove(req);
				if(gen!=loadGeneration || getActivity()==null)
					return;
				AccountSession session=AccountSessionManager.get(accountID);
				for(Account acc : result){
					if(followersList.size()>=MAX_ACCOUNTS_PER_LIST)
						break;
					if(acc==null || TextUtils.isEmpty(acc.id))
						continue;
					if(followerIds.add(acc.id)){
						followersList.add(new RelationshipItem(acc, followersList.size(), session));
					}
				}
				updateLoadingProgressText();
				String nextMaxID=result.getNextPageMaxID();
				if(!result.isEmpty()
						&& followersList.size()<MAX_ACCOUNTS_PER_LIST
						&& !TextUtils.isEmpty(nextMaxID)
						&& seenMaxIDs.add(nextMaxID)){
					fetchFollowersPage(gen, nextMaxID, seenMaxIDs);
				}else{
					loadingFollowers=false;
					onHalfLoadFinished(gen);
				}
			}

			@Override
			public void onError(ErrorResponse error){
				activeRequests.remove(req);
				if(gen!=loadGeneration || getActivity()==null)
					return;
				followersFailed=true;
				loadingFollowers=false;
				onHalfLoadFinished(gen);
			}
		}).exec(accountID);
	}

	private void onHalfLoadFinished(int gen){
		if(gen!=loadGeneration || getActivity()==null)
			return;
		if(loadingFollowing || loadingFollowers)
			return;

		refreshLayout.setRefreshing(false);
		if(followingFailed && followersFailed && followingList.isEmpty() && followersList.isEmpty()){
			updateVisibilityStates();
			return;
		}
		hasLoadedOnce=true;
		updateVisibilityStates();
		applyFiltersAndSort();
		if(followingFailed || followersFailed){
			Toast.makeText(getActivity(), R.string.ra_rel_load_error, Toast.LENGTH_SHORT).show();
		}
	}

	private void updateLoadingProgressText(){
		if(loadingText==null || getActivity()==null)
			return;
		loadingText.setText(getString(R.string.ra_rel_loading_progress, followingList.size(), followersList.size()));
	}

	private void updateVisibilityStates(){
		if(list==null || loadingWrap==null || errorWrap==null)
			return;
		boolean isLoading=loadingFollowing || loadingFollowers;
		if(isLoading && !hasLoadedOnce){
			list.setVisibility(View.GONE);
			errorWrap.setVisibility(View.GONE);
			loadingWrap.setVisibility(View.VISIBLE);
			if(bulkBarWrap!=null) bulkBarWrap.setVisibility(View.GONE);
		}else if(!isLoading && !hasLoadedOnce && followingFailed && followersFailed){
			list.setVisibility(View.GONE);
			loadingWrap.setVisibility(View.GONE);
			errorWrap.setVisibility(View.VISIBLE);
			if(bulkBarWrap!=null) bulkBarWrap.setVisibility(View.GONE);
		}else{
			loadingWrap.setVisibility(View.GONE);
			errorWrap.setVisibility(View.GONE);
			list.setVisibility(View.VISIBLE);
			if(bulkBarWrap!=null) bulkBarWrap.setVisibility(View.VISIBLE);
		}
	}

	private List<RelationshipItem> getRelationScopeList(){
		if(relationFilter==RelationFilter.FOLLOWING){
			return followingList;
		}else if(relationFilter==RelationFilter.FOLLOWERS){
			return followersList;
		}else{
			List<RelationshipItem> mutual=new ArrayList<>();
			for(RelationshipItem item : followingList){
				if(followerIds.contains(item.account.id))
					mutual.add(item);
			}
			return mutual;
		}
	}

	private boolean isInactive(Account account, LocalDate cutoff){
		return account.lastStatusAt==null || account.lastStatusAt.isBefore(cutoff);
	}

	private void applyFiltersAndSort(){
		LocalDate inactiveCutoff=LocalDate.now().minusDays(INACTIVE_DAYS_THRESHOLD);
		List<RelationshipItem> scope=getRelationScopeList();

		filteredList.clear();
		Set<String> visibleIds=new HashSet<>();
		for(RelationshipItem item : scope){
			Account acc=item.account;
			if(statusFilter==StatusFilter.ACTIVE && (acc.moved!=null || acc.suspended))
				continue;
			if(statusFilter==StatusFilter.MOVED && acc.moved==null)
				continue;
			if(activityFilter==ActivityFilter.INACTIVE && !isInactive(acc, inactiveCutoff))
				continue;
			filteredList.add(item);
			visibleIds.add(acc.id);
		}

		// Keep selection restricted to currently visible accounts to prevent accidental bulk actions
		selectedIds.retainAll(visibleIds);

		if(sortOrder==SortOrder.NEWEST_FIRST){
			filteredList.sort(Comparator.comparingInt(a->a.originalIndex));
		}else{
			filteredList.sort((a, b)->{
				LocalDate da=a.account.lastStatusAt;
				LocalDate db=b.account.lastStatusAt;
				if(da==null && db==null)
					return Integer.compare(a.originalIndex, b.originalIndex);
				if(da==null)
					return 1;
				if(db==null)
					return -1;
				int cmp=db.compareTo(da);
				return cmp!=0 ? cmp : Integer.compare(a.originalIndex, b.originalIndex);
			});
		}

		if(adapter!=null){
			adapter.notifyDataSetChanged();
		}
		updateBulkBar();
		if(imgLoader!=null){
			imgLoader.updateImages();
		}
	}

	private void updateBulkBar(){
		if(selectAllCheckbox==null || selectedCountView==null || bulkActionBtn==null || getActivity()==null)
			return;
		int selCount=selectedIds.size();
		boolean allSelected=!filteredList.isEmpty() && selCount==filteredList.size();
		selectAllCheckbox.setEnabled(!filteredList.isEmpty());
		selectAllCheckbox.setChecked(allSelected);
		selectedCountView.setText(selCount>0 ? getString(R.string.ra_rel_selected_count, selCount) : "");

		boolean isRemoveFollowers=(relationFilter==RelationFilter.FOLLOWERS);
		bulkActionBtn.setText(getString(
				isRemoveFollowers ? R.string.ra_rel_remove_followers_selected : R.string.ra_rel_unfollow_selected,
				selCount));
		bulkActionBtn.setEnabled(selCount>0);
		bulkActionBtn.setAlpha(selCount>0 ? 1f : 0.45f);
	}

	private int countMutual(){
		int count=0;
		for(RelationshipItem item : followingList){
			if(followerIds.contains(item.account.id))
				count++;
		}
		return count;
	}

	private int countInactiveInScope(){
		LocalDate cutoff=LocalDate.now().minusDays(INACTIVE_DAYS_THRESHOLD);
		int count=0;
		for(RelationshipItem item : getRelationScopeList()){
			if(isInactive(item.account, cutoff))
				count++;
		}
		return count;
	}

	private int countMovedInScope(){
		int count=0;
		for(RelationshipItem item : getRelationScopeList()){
			if(item.account.moved!=null)
				count++;
		}
		return count;
	}

	private void setRelationFilter(RelationFilter next){
		if(relationFilter==next)
			return;
		relationFilter=next;
		selectedIds.clear();
		applyFiltersAndSort();
	}

	private void setStatusFilter(StatusFilter next){
		if(statusFilter==next)
			return;
		statusFilter=next;
		applyFiltersAndSort();
	}

	private void setActivityFilter(ActivityFilter next){
		if(activityFilter==next)
			return;
		activityFilter=next;
		applyFiltersAndSort();
	}

	private void setSortOrder(SortOrder next){
		if(sortOrder==next)
			return;
		sortOrder=next;
		applyFiltersAndSort();
	}

	private void toggleSelectAll(boolean selectAll){
		selectedIds.clear();
		if(selectAll){
			for(RelationshipItem item : filteredList){
				selectedIds.add(item.account.id);
			}
		}
		updateBulkBar();
		adapter.notifyDataSetChanged();
	}

	private void confirmBulkAction(){
		if(selectedIds.isEmpty() || getActivity()==null)
			return;
		final List<String> targetIds=new ArrayList<>(selectedIds);
		final boolean isRemoveFollowers=(relationFilter==RelationFilter.FOLLOWERS);
		int count=targetIds.size();

		new M3AlertDialogBuilder(getActivity())
				.setTitle(isRemoveFollowers ? R.string.ra_rel_confirm_remove_title : R.string.ra_rel_confirm_unfollow_title)
				.setMessage(getString(isRemoveFollowers ? R.string.ra_rel_confirm_remove_message : R.string.ra_rel_confirm_unfollow_message, count))
				.setPositiveButton(isRemoveFollowers ? R.string.ra_rel_action_remove : R.string.ra_rel_action_unfollow,
						(dlg, which)->executeBulkAction(targetIds, isRemoveFollowers))
				.setNegativeButton(R.string.cancel, null)
				.show();
	}

	private void executeBulkAction(List<String> targetIds, boolean isRemoveFollowers){
		Activity activity=getActivity();
		if(activity==null || targetIds.isEmpty())
			return;

		bulkActionCancelled=false;
		LinearLayout progressContent=new LinearLayout(activity);
		progressContent.setOrientation(LinearLayout.HORIZONTAL);
		progressContent.setGravity(Gravity.CENTER_VERTICAL);
		int pad=V.dp(20);
		progressContent.setPadding(pad, pad, pad, V.dp(8));

		ProgressBar pb=new ProgressBar(activity);
		pb.setIndeterminateTintList(ColorStateList.valueOf(UiUtils.getThemeColor(activity, R.attr.colorM3Primary)));
		LinearLayout.LayoutParams pbLp=new LinearLayout.LayoutParams(V.dp(28), V.dp(28));
		pbLp.setMarginEnd(V.dp(16));
		progressContent.addView(pb, pbLp);

		TextView progressLabel=new TextView(activity);
		progressLabel.setTextColor(UiUtils.getThemeColor(activity, R.attr.colorM3OnSurface));
		progressLabel.setTextSize(15);
		progressLabel.setText(getString(R.string.ra_rel_processing, 1, targetIds.size()));
		progressContent.addView(progressLabel);

		bulkProgressDialog=new M3AlertDialogBuilder(activity)
				.setTitle(isRemoveFollowers ? R.string.ra_rel_confirm_remove_title : R.string.ra_rel_confirm_unfollow_title)
				.setView(progressContent)
				.setCancelable(false)
				.setNegativeButton(R.string.cancel, (d, w)->bulkActionCancelled=true)
				.show();

		processBulkStep(targetIds, 0, isRemoveFollowers, 0, 0, progressLabel);
	}

	private void processBulkStep(List<String> targetIds, int index, boolean isRemoveFollowers,
								 int succeeded, int failed, TextView progressLabel){
		if(getActivity()==null || bulkActionCancelled || index>=targetIds.size()){
			finishBulkAction(isRemoveFollowers, succeeded, failed);
			return;
		}
		progressLabel.setText(getString(R.string.ra_rel_processing, index+1, targetIds.size()));
		String targetId=targetIds.get(index);

		MastodonAPIRequest<Relationship> req=isRemoveFollowers
				? new RemoveFollower(targetId)
				: new SetAccountFollowed(targetId, false, false);
		activeRequests.add(req);
		req.setCallback(new Callback<>(){
			@Override
			public void onSuccess(Relationship result){
				activeRequests.remove(req);
				if(getActivity()==null)
					return;
				if(isRemoveFollowers){
					removeFromLocalList(followersList, followerIds, targetId);
				}else{
					removeFromLocalList(followingList, followingIds, targetId);
				}
				selectedIds.remove(targetId);
				scheduleNextBulkStep(targetIds, index+1, isRemoveFollowers, succeeded+1, failed, progressLabel);
			}

			@Override
			public void onError(ErrorResponse error){
				activeRequests.remove(req);
				if(getActivity()==null)
					return;
				scheduleNextBulkStep(targetIds, index+1, isRemoveFollowers, succeeded, failed+1, progressLabel);
			}
		}).exec(accountID);
	}

	private void scheduleNextBulkStep(List<String> targetIds, int nextIndex, boolean isRemoveFollowers,
									  int succeeded, int failed, TextView progressLabel){
		if(bulkActionCancelled || nextIndex>=targetIds.size()){
			finishBulkAction(isRemoveFollowers, succeeded, failed);
			return;
		}
		mainHandler.postDelayed(()->processBulkStep(targetIds, nextIndex, isRemoveFollowers, succeeded, failed, progressLabel),
				BULK_ACTION_DELAY_MS);
	}

	private void finishBulkAction(boolean isRemoveFollowers, int succeeded, int failed){
		if(bulkProgressDialog!=null && bulkProgressDialog.isShowing()){
			bulkProgressDialog.dismiss();
		}
		bulkProgressDialog=null;
		if(getActivity()==null)
			return;
		applyFiltersAndSort();
		String message;
		if(failed>0){
			message=getString(R.string.ra_rel_done_with_errors, succeeded, failed);
		}else{
			message=getString(isRemoveFollowers ? R.string.ra_rel_done_remove : R.string.ra_rel_done_unfollow, succeeded);
		}
		Toast.makeText(getActivity(), message, Toast.LENGTH_SHORT).show();
	}

	private void removeFromLocalList(List<RelationshipItem> items, Set<String> idSet, String accountId){
		idSet.remove(accountId);
		Iterator<RelationshipItem> it=items.iterator();
		while(it.hasNext()){
			if(accountId.equals(it.next().account.id)){
				it.remove();
				break;
			}
		}
	}

	private String formatLastActivity(LocalDate lastStatusAt){
		if(lastStatusAt==null)
			return getString(R.string.ra_rel_activity_none);
		long days=ChronoUnit.DAYS.between(lastStatusAt, LocalDate.now());
		if(days<=0)
			return getString(R.string.ra_rel_activity_today);
		if(days==1)
			return getString(R.string.ra_rel_activity_yesterday);
		if(days<30)
			return getString(R.string.ra_rel_activity_days, days);
		if(days<365){
			long months=Math.max(1, days/30);
			return getString(R.string.ra_rel_activity_months, months);
		}
		return getString(R.string.ra_rel_activity_over_year);
	}

	private void openProfile(Account account){
		if(getActivity()==null || account==null)
			return;
		Bundle args=new Bundle();
		args.putString("account", accountID);
		args.putParcelable("profileAccount", Parcels.wrap(account));
		Nav.go(getActivity(), ProfileFragment.class, args);
	}

	private static class RelationshipItem{
		final Account account;
		final int originalIndex;
		final ImageLoaderRequest avaRequest;
		final CharSequence parsedName;
		final CustomEmojiHelper emojiHelper;

		RelationshipItem(Account account, int originalIndex, AccountSession session){
			this.account=account;
			this.originalIndex=originalIndex;
			this.avaRequest=new UrlImageLoaderRequest(
					TextUtils.isEmpty(account.avatar) ? session.getDefaultAvatarUrl() :
							GlobalUserPreferences.playGifs ? account.avatar : account.avatarStatic,
					V.dp(42), V.dp(42));
			this.emojiHelper=new CustomEmojiHelper();
			if(session.getLocalPreferences().customEmojiInNames)
				this.parsedName=HtmlParser.parseCustomEmoji(account.getDisplayName(), account.emojis);
			else
				this.parsedName=account.getDisplayName();
			this.emojiHelper.setText(this.parsedName);
		}
	}

	private class RelationshipsAdapter extends UsableRecyclerView.Adapter<RecyclerView.ViewHolder> implements ImageLoaderRecyclerAdapter{
		private static final int TYPE_HEADER=0;
		private static final int TYPE_ACCOUNT=1;
		private static final int TYPE_EMPTY=2;

		RelationshipsAdapter(){
			super(imgLoader);
		}

		@Override
		public int getItemViewType(int position){
			if(position==0)
				return TYPE_HEADER;
			if(filteredList.isEmpty())
				return TYPE_EMPTY;
			return TYPE_ACCOUNT;
		}

		@NonNull
		@Override
		public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType){
			if(viewType==TYPE_HEADER){
				return new HeaderHolder(parent);
			}else if(viewType==TYPE_EMPTY){
				TextView tv=new TextView(getActivity());
				tv.setLayoutParams(new RecyclerView.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
				tv.setGravity(Gravity.CENTER);
				tv.setPadding(V.dp(24), V.dp(48), V.dp(24), V.dp(48));
				tv.setText(R.string.ra_rel_empty);
				tv.setTextColor(UiUtils.getThemeColor(getActivity(), R.attr.colorM3OnSurfaceVariant));
				tv.setTextSize(15);
				return new RecyclerView.ViewHolder(tv){};
			}
			return new AccountRowHolder(parent);
		}

		@Override
		public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position){
			if(holder instanceof HeaderHolder hh){
				hh.bindHeader();
			}else if(holder instanceof AccountRowHolder arh){
				arh.bind(filteredList.get(position-1));
			}
			super.onBindViewHolder(holder, position);
		}

		@Override
		public int getItemCount(){
			return 1 + (filteredList.isEmpty() ? 1 : filteredList.size());
		}

		@Override
		public int getImageCountForItem(int position){
			if(position==0 || filteredList.isEmpty())
				return 0;
			return filteredList.get(position-1).emojiHelper.getImageCount()+1;
		}

		@Override
		public ImageLoaderRequest getImageRequest(int position, int image){
			RelationshipItem item=filteredList.get(position-1);
			return image==0 ? item.avaRequest : item.emojiHelper.getImageRequest(image-1);
		}
	}

	private class HeaderHolder extends RecyclerView.ViewHolder{
		private final TextView statsLine1, statsLine2, toggleFiltersBtn;
		private final View filtersContainer;
		private final TextView chipRelFollowing, chipRelFollowers, chipRelMutual;
		private final TextView chipStatusAll, chipStatusActive, chipStatusMoved;
		private final TextView chipActivityAll, chipActivityInactive;
		private final TextView chipSortNewest, chipSortActive;

		HeaderHolder(ViewGroup parent){
			super(LayoutInflater.from(getActivity()).inflate(R.layout.item_account_relationships_header, parent, false));
			statsLine1=itemView.findViewById(R.id.stats_line1);
			statsLine2=itemView.findViewById(R.id.stats_line2);
			toggleFiltersBtn=itemView.findViewById(R.id.btn_toggle_filters);
			filtersContainer=itemView.findViewById(R.id.filters_container);

			chipRelFollowing=itemView.findViewById(R.id.chip_rel_following);
			chipRelFollowers=itemView.findViewById(R.id.chip_rel_followers);
			chipRelMutual=itemView.findViewById(R.id.chip_rel_mutual);

			chipStatusAll=itemView.findViewById(R.id.chip_status_all);
			chipStatusActive=itemView.findViewById(R.id.chip_status_active);
			chipStatusMoved=itemView.findViewById(R.id.chip_status_moved);

			chipActivityAll=itemView.findViewById(R.id.chip_activity_all);
			chipActivityInactive=itemView.findViewById(R.id.chip_activity_inactive);

			chipSortNewest=itemView.findViewById(R.id.chip_sort_newest);
			chipSortActive=itemView.findViewById(R.id.chip_sort_active);

			toggleFiltersBtn.setOnClickListener(v->{
				filtersExpanded=!filtersExpanded;
				bindHeader();
			});

			chipRelFollowing.setOnClickListener(v->setRelationFilter(RelationFilter.FOLLOWING));
			chipRelFollowers.setOnClickListener(v->setRelationFilter(RelationFilter.FOLLOWERS));
			chipRelMutual.setOnClickListener(v->setRelationFilter(RelationFilter.MUTUAL));

			chipStatusAll.setOnClickListener(v->setStatusFilter(StatusFilter.ALL));
			chipStatusActive.setOnClickListener(v->setStatusFilter(StatusFilter.ACTIVE));
			chipStatusMoved.setOnClickListener(v->setStatusFilter(StatusFilter.MOVED));

			chipActivityAll.setOnClickListener(v->setActivityFilter(ActivityFilter.ALL));
			chipActivityInactive.setOnClickListener(v->setActivityFilter(ActivityFilter.INACTIVE));

			chipSortNewest.setOnClickListener(v->setSortOrder(SortOrder.NEWEST_FIRST));
			chipSortActive.setOnClickListener(v->setSortOrder(SortOrder.MOST_ACTIVE));
		}

		void bindHeader(){
			statsLine1.setText(getString(R.string.ra_rel_stats_line1,
					followingList.size(), followersList.size(), countMutual()));
			statsLine2.setText(getString(R.string.ra_rel_stats_line2,
					countInactiveInScope(), countMovedInScope(), filteredList.size()));

			toggleFiltersBtn.setSelected(filtersExpanded);
			toggleFiltersBtn.setText(getString(R.string.ra_rel_filters)+(filtersExpanded ? " ▲" : " ▼"));
			filtersContainer.setVisibility(filtersExpanded ? View.VISIBLE : View.GONE);

			chipRelFollowing.setSelected(relationFilter==RelationFilter.FOLLOWING);
			chipRelFollowers.setSelected(relationFilter==RelationFilter.FOLLOWERS);
			chipRelMutual.setSelected(relationFilter==RelationFilter.MUTUAL);

			chipStatusAll.setSelected(statusFilter==StatusFilter.ALL);
			chipStatusActive.setSelected(statusFilter==StatusFilter.ACTIVE);
			chipStatusMoved.setSelected(statusFilter==StatusFilter.MOVED);

			chipActivityAll.setSelected(activityFilter==ActivityFilter.ALL);
			chipActivityInactive.setSelected(activityFilter==ActivityFilter.INACTIVE);

			chipSortNewest.setSelected(sortOrder==SortOrder.NEWEST_FIRST);
			chipSortActive.setSelected(sortOrder==SortOrder.MOST_ACTIVE);
		}
	}

	private class AccountRowHolder extends BindableViewHolder<RelationshipItem> implements ImageLoaderViewHolder{
		private final CheckBox checkbox;
		private final ImageView avatar, mutualIcon;
		private final TextView name, username, lastActivity, badgeMoved, badgeSuspended;
		private final View badgesRow;

		AccountRowHolder(ViewGroup parent){
			super(getActivity(), R.layout.item_account_relationship, parent);
			checkbox=findViewById(R.id.checkbox);
			checkbox.setButtonTintList(checkboxTint);
			avatar=findViewById(R.id.avatar);
			avatar.setOutlineProvider(OutlineProviders.roundedRect(10));
			avatar.setClipToOutline(true);
			name=findViewById(R.id.name);
			username=findViewById(R.id.username);
			badgesRow=findViewById(R.id.badges_row);
			badgeMoved=findViewById(R.id.badge_moved);
			badgeSuspended=findViewById(R.id.badge_suspended);
			mutualIcon=findViewById(R.id.mutual_icon);
			lastActivity=findViewById(R.id.last_activity);

			checkbox.setOnClickListener(v->{
				if(item==null)
					return;
				if(checkbox.isChecked())
					selectedIds.add(item.account.id);
				else
					selectedIds.remove(item.account.id);
				updateBulkBar();
			});

			itemView.setOnClickListener(v->{
				if(item!=null)
					openProfile(item.account);
			});
		}

		@SuppressLint("SetTextI18n")
		@Override
		public void onBind(RelationshipItem item){
			checkbox.setChecked(selectedIds.contains(item.account.id));
			name.setText(item.parsedName);
			username.setText("@"+item.account.acct);

			boolean isMutual=followingIds.contains(item.account.id) && followerIds.contains(item.account.id);
			mutualIcon.setVisibility(isMutual ? View.VISIBLE : View.GONE);

			boolean isMoved=item.account.moved!=null;
			boolean isSuspended=item.account.suspended;
			badgeMoved.setVisibility(isMoved ? View.VISIBLE : View.GONE);
			badgeSuspended.setVisibility(isSuspended ? View.VISIBLE : View.GONE);
			badgesRow.setVisibility((isMoved || isSuspended) ? View.VISIBLE : View.GONE);

			lastActivity.setText(formatLastActivity(item.account.lastStatusAt));
		}

		@Override
		public void setImage(int index, Drawable image){
			if(index==0){
				avatar.setImageDrawable(image);
			}else if(item!=null){
				item.emojiHelper.setImageDrawable(index-1, image);
				name.setText(name.getText());
			}
			if(image instanceof Animatable a && !a.isRunning())
				a.start();
		}

		@Override
		public void clearImage(int index){
			if(index==0){
				avatar.setImageDrawable(avatarPlaceholder);
			}else{
				setImage(index, null);
			}
		}
	}
}
