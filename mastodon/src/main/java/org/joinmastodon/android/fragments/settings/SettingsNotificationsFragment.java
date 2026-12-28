package org.joinmastodon.android.fragments.settings;

import android.app.AlertDialog;
import android.app.NotificationManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.View;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;

import com.squareup.otto.Subscribe;

import org.joinmastodon.android.BuildConfig;
import org.joinmastodon.android.E;
import org.joinmastodon.android.GlobalUserPreferences;
import org.joinmastodon.android.R;
import org.joinmastodon.android.api.PushSubscriptionManager;
import org.joinmastodon.android.api.session.AccountLocalPreferences;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.events.PushSubscriptionUpdatedEvent;
import org.joinmastodon.android.model.PushSubscription;
import org.joinmastodon.android.model.viewmodel.CheckableListItem;
import org.joinmastodon.android.model.viewmodel.ListItem;
import org.joinmastodon.android.ui.M3AlertDialogBuilder;
import org.joinmastodon.android.ui.utils.HideableSingleViewRecyclerAdapter;
import org.joinmastodon.android.ui.utils.UiUtils;
import org.joinmastodon.android.utils.UnifiedPushHelper;
import org.unifiedpush.android.connector.UnifiedPush;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import androidx.recyclerview.widget.RecyclerView;
import me.grishka.appkit.utils.MergeRecyclerAdapter;
import me.grishka.appkit.utils.V;

public class SettingsNotificationsFragment extends BaseSettingsFragment<Void>{
	private PushSubscription pushSubscription;
	private CheckableListItem<Void> pauseItem;
	private ListItem<Void> policyItem;
	private MergeRecyclerAdapter mergeAdapter;

	private HideableSingleViewRecyclerAdapter bannerAdapter;
	private ImageView bannerIcon;
	private TextView bannerText;
	private TextView bannerTitle;
	private Button bannerButton;

	private CheckableListItem<Void> mentionsItem, boostsItem, favoritesItem, followersItem, pollsItem;
	private List<CheckableListItem<Void>> typeItems;
	private boolean needUpdateNotificationSettings;
	private boolean notificationsAllowed=true;

	private boolean useUnifiedPush = false;
	private boolean hasAnyUnifiedPushDistrib = false;
	private CheckableListItem<Void> uniformIconItem, deleteItem, onlyLatestItem, unifiedPushItem;
	private CheckableListItem<Void> postsItem, updateItem;

	private CheckableListItem<Void> swapBookmarkWithReblogItem;
	private ListItem<Void> unifiedPushStatusItem, reregisterPushItem;
	private boolean autoRegistrationAttempted;

	private AccountLocalPreferences lp;

	@Override
	public void onCreate(Bundle savedInstanceState){
		super.onCreate(savedInstanceState);
		setTitle(R.string.settings_notifications);
		lp=AccountSessionManager.get(accountID).getLocalPreferences();
		E.register(this);

		getPushSubscription();
		useUnifiedPush=UnifiedPushHelper.isUnifiedPushEnabled(getContext());
		hasAnyUnifiedPushDistrib=UnifiedPushHelper.hasAnyDistributorInstalled(getContext());

		onDataLoaded(List.of(
				pauseItem=new CheckableListItem<>(getString(R.string.pause_all_notifications), getPauseItemSubtitle(), CheckableListItem.Style.SWITCH, false, R.drawable.ic_fluent_alert_snooze_24_regular, i->onPauseNotificationsClick(false)),
				policyItem=new ListItem<>(R.string.settings_notifications_policy, 0, R.drawable.ic_fluent_people_24_regular, this::onNotificationsPolicyClick, 0, true),

				mentionsItem=new CheckableListItem<>(R.string.notification_type_mentions_and_replies, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.mention, R.drawable.ic_fluent_mention_24_regular, i->toggleNotificationType(mentionsItem)),
				boostsItem=new CheckableListItem<>(R.string.notification_type_reblog, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.reblog, R.drawable.ic_fluent_arrow_repeat_all_24_regular, i->toggleNotificationType(boostsItem)),
				favoritesItem=new CheckableListItem<>(R.string.notification_type_favorite, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.favourite, R.drawable.ic_fluent_star_24_regular, i->toggleNotificationType(favoritesItem)),
				followersItem=new CheckableListItem<>(R.string.notification_type_follow, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.follow, R.drawable.ic_fluent_person_add_24_regular, i->toggleNotificationType(followersItem)),
				pollsItem=new CheckableListItem<>(R.string.notification_type_poll, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.poll, R.drawable.ic_fluent_poll_24_regular, i->toggleNotificationType(pollsItem)),
				updateItem=new CheckableListItem<>(R.string.sk_notification_type_update, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.update, R.drawable.ic_fluent_history_24_regular, i->toggleNotificationType(updateItem)),
				postsItem=new CheckableListItem<>(R.string.sk_notification_type_posts, 0, CheckableListItem.Style.CHECKBOX, pushSubscription.alerts.status, R.drawable.ic_fluent_chat_24_regular, i->toggleNotificationType(postsItem), true),

				uniformIconItem=new CheckableListItem<>(R.string.sk_settings_uniform_icon_for_notifications, R.string.mo_setting_uniform_summary, CheckableListItem.Style.SWITCH, GlobalUserPreferences.uniformNotificationIcon, R.drawable.ic_ntf_logo, i->toggleCheckableItem(uniformIconItem)),
				swapBookmarkWithReblogItem=new CheckableListItem<>(R.string.mo_swap_bookmark_with_reblog, R.string.mo_swap_bookmark_with_reblog_summary, CheckableListItem.Style.SWITCH, GlobalUserPreferences.swapBookmarkWithBoostAction, R.drawable.ic_boost, i->toggleCheckableItem(swapBookmarkWithReblogItem)),
				deleteItem=new CheckableListItem<>(R.string.sk_settings_enable_delete_notifications, 0, CheckableListItem.Style.SWITCH, GlobalUserPreferences.enableDeleteNotifications, R.drawable.ic_fluent_mail_inbox_dismiss_24_regular, i->toggleCheckableItem(deleteItem)),
				onlyLatestItem=new CheckableListItem<>(R.string.sk_settings_single_notification, 0, CheckableListItem.Style.SWITCH, lp.keepOnlyLatestNotification, R.drawable.ic_fluent_convert_range_24_regular, i->toggleCheckableItem(onlyLatestItem), true),
				unifiedPushItem=new CheckableListItem<>(R.string.sk_settings_unifiedpush, 0, CheckableListItem.Style.SWITCH, useUnifiedPush, R.drawable.ic_fluent_alert_arrow_up_24_regular, i->onUnifiedPushClick()),
				unifiedPushStatusItem=new ListItem<>(getString(R.string.ra_unifiedpush_status), getUnifiedPushStatusSummary(), R.drawable.ic_fluent_info_24_regular, this::onUnifiedPushStatusClick),
				reregisterPushItem=new ListItem<>(R.string.ra_reregister_push, 0, R.drawable.ic_fluent_arrow_sync_24_regular, this::onReregisterPushClick, 0, true)
		));

		typeItems=List.of(mentionsItem, boostsItem, favoritesItem, followersItem, pollsItem, updateItem, postsItem);
		pauseItem.checkedChangeListener=checked->onPauseNotificationsClick(true);
		unifiedPushItem.checkedChangeListener=checked->onUnifiedPushClick();
		updatePolicyItem(null);
		updatePauseItem();
		updateNotificationControlsState();
	}

	@Override
	public void onDestroy(){
		super.onDestroy();
		E.unregister(this);
	}

	@Override
	protected void doLoadData(int offset, int count){}

	@Override
	public void onPause(){
		super.onPause();
		saveNotificationSettingsIfNeeded();
	}

	@Override
	protected void onHidden(){
		super.onHidden();
		saveNotificationSettingsIfNeeded();
	}

	private void toggleNotificationType(CheckableListItem<Void> item){
		toggleCheckableItem(item);
		needUpdateNotificationSettings=true;
	}

	private void saveNotificationSettingsIfNeeded(){
		PushSubscription ps=getPushSubscription();
		needUpdateNotificationSettings|=mentionsItem.checked!=ps.alerts.mention
				|| boostsItem.checked!=ps.alerts.reblog
				|| favoritesItem.checked!=ps.alerts.favourite
				|| followersItem.checked!=ps.alerts.follow
				|| pollsItem.checked!=ps.alerts.poll
				|| postsItem.checked!=ps.alerts.status
				|| updateItem.checked!=ps.alerts.update;
		GlobalUserPreferences.uniformNotificationIcon=uniformIconItem.checked;
		GlobalUserPreferences.enableDeleteNotifications=deleteItem.checked;
		GlobalUserPreferences.swapBookmarkWithBoostAction=swapBookmarkWithReblogItem.checked;
		GlobalUserPreferences.save();
		lp.keepOnlyLatestNotification=onlyLatestItem.checked;
		lp.save();
		if(needUpdateNotificationSettings){
			ps.alerts.mention=mentionsItem.checked;
			ps.alerts.reblog=boostsItem.checked;
			ps.alerts.favourite=favoritesItem.checked;
			ps.alerts.follow=followersItem.checked;
			ps.alerts.poll=pollsItem.checked;
			ps.alerts.status=postsItem.checked;
			ps.alerts.update=updateItem.checked;
			needUpdateNotificationSettings=false;
			AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
			if(session!=null && (PushSubscriptionManager.arePushNotificationsAvailable() || UnifiedPushHelper.isUnifiedPushEnabled(getContext()))){
				session.getPushSubscriptionManager().updatePushSettings(ps);
			}
		}
	}

	@Override
	protected void onShown(){
		super.onShown();
		useUnifiedPush=UnifiedPushHelper.isUnifiedPushEnabled(getContext());
		hasAnyUnifiedPushDistrib=UnifiedPushHelper.hasAnyDistributorInstalled(getContext());
		updateUnifiedPushStatus();
		updateNotificationControlsState();
		updateBanner();
		if(itemsAdapter!=null){
			itemsAdapter.notifyDataSetChanged();
		}
		maybeAutoRegisterUnifiedPush();
	}

	private void maybeAutoRegisterUnifiedPush(){
		if(autoRegistrationAttempted || getContext()==null)
			return;
		AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
		if(session==null || !UnifiedPushHelper.isUnifiedPushEnabled(getContext()))
			return;
		if(UnifiedPushHelper.isAccountSubscriptionActive(session))
			return;
		autoRegistrationAttempted=true;
		PushSubscriptionManager psm=session.getPushSubscriptionManager();
		if(psm.hasSavedUnifiedPushEndpoint()){
			psm.registerWithSavedUnifiedPushEndpoint(getPushSubscription());
		}else{
			UnifiedPushHelper.registerAccount(getContext(), session);
		}
	}

	@Subscribe
	public void onPushSubscriptionUpdated(PushSubscriptionUpdatedEvent ev){
		if(ev==null || !accountID.equals(ev.accountID) || getActivity()==null || getContext()==null)
			return;
		AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
		if(ev.success && session!=null && session.pushSubscription!=null && !needUpdateNotificationSettings){
			pushSubscription=session.pushSubscription.clone();
			syncCheckboxesFromSubscription();
		}
		updateUnifiedPushStatus();
		updateNotificationControlsState();
		updateBanner();
		if(itemsAdapter!=null){
			itemsAdapter.notifyDataSetChanged();
		}
	}

	private void syncCheckboxesFromSubscription(){
		PushSubscription ps=getPushSubscription();
		if(ps.alerts==null)
			ps.alerts=PushSubscription.Alerts.ofAll();
		if(ps.policy==null)
			ps.policy=PushSubscription.Policy.ALL;
		mentionsItem.checked=ps.alerts.mention;
		boostsItem.checked=ps.alerts.reblog;
		favoritesItem.checked=ps.alerts.favourite;
		followersItem.checked=ps.alerts.follow;
		pollsItem.checked=ps.alerts.poll;
		updateItem.checked=ps.alerts.update;
		postsItem.checked=ps.alerts.status;
		updatePolicyItemSubtitle();
	}

	private void updateNotificationControlsState(){
		if(getContext()==null)
			return;
		boolean allowed=areNotificationsAllowed();
		notificationsAllowed=allowed;
		useUnifiedPush=UnifiedPushHelper.isUnifiedPushEnabled(getContext());
		boolean pushAvailable=PushSubscriptionManager.arePushNotificationsAvailable() || useUnifiedPush;
		PushSubscription ps=getPushSubscription();

		pauseItem.isEnabled=allowed;
		policyItem.isEnabled=allowed && pushAvailable;
		for(CheckableListItem<Void> item:typeItems){
			item.isEnabled=allowed && pushAvailable && ps.policy!=PushSubscription.Policy.NONE;
		}
		unifiedPushItem.isEnabled=hasAnyUnifiedPushDistrib || useUnifiedPush;
		unifiedPushItem.subtitleRes=unifiedPushItem.isEnabled ? 0 : R.string.sk_settings_unifiedpush_no_distributor_body;
		unifiedPushItem.checked=useUnifiedPush;
		unifiedPushStatusItem.isEnabled=true;
		reregisterPushItem.isEnabled=useUnifiedPush;
	}

	@Override
	protected RecyclerView.Adapter<?> getAdapter(){
		View banner=getActivity().getLayoutInflater().inflate(R.layout.item_settings_banner, list, false);
		bannerTitle=banner.findViewById(R.id.title);
		bannerText=banner.findViewById(R.id.text);
		bannerIcon=banner.findViewById(R.id.icon);
		bannerButton=banner.findViewById(R.id.button);
		bannerAdapter=new HideableSingleViewRecyclerAdapter(banner);
		bannerAdapter.setVisible(false);
		banner.findViewById(R.id.button2).setVisibility(View.GONE);
		banner.findViewById(R.id.title).setVisibility(View.GONE);

		mergeAdapter=new MergeRecyclerAdapter();
		mergeAdapter.addAdapter(bannerAdapter);
		mergeAdapter.addAdapter(super.getAdapter());
		return mergeAdapter;
	}

	@Override
	protected int indexOfItemsAdapter(){
		return mergeAdapter.getPositionForAdapter(itemsAdapter);
	}

	@Override
	public void onViewCreated(View view, Bundle savedInstanceState){
		super.onViewCreated(view, savedInstanceState);
		updateBanner();
	}

	private boolean areNotificationsAllowed(){
		return Build.VERSION.SDK_INT<Build.VERSION_CODES.N || getActivity().getSystemService(NotificationManager.class).areNotificationsEnabled();
	}

	private PushSubscription getPushSubscription(){
		if(pushSubscription!=null)
			return pushSubscription;
		AccountSession session=AccountSessionManager.getInstance().getAccount(accountID);
		if(session.pushSubscription==null){
			pushSubscription=new PushSubscription();
			pushSubscription.alerts=PushSubscription.Alerts.ofAll();
			pushSubscription.policy=PushSubscription.Policy.ALL;
		}else{
			pushSubscription=session.pushSubscription.clone();
			if(pushSubscription.alerts==null)
				pushSubscription.alerts=PushSubscription.Alerts.ofAll();
			if(pushSubscription.policy==null)
				pushSubscription.policy=PushSubscription.Policy.ALL;
		}
		return pushSubscription;
	}

	private String getPauseItemSubtitle(){
		return getString(R.string.pause_notifications_off);
	}

	private void resumePausedNotifications(){
		AccountSessionManager.get(accountID).getLocalPreferences().setNotificationsPauseEndTime(0);
		updatePauseItem();
	}

	private void openSystemNotificationSettings(){
		Intent intent;
		if(Build.VERSION.SDK_INT<Build.VERSION_CODES.O){
			intent=new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", getActivity().getPackageName(), null));
		}else{
			intent=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS);
			intent.putExtra(Settings.EXTRA_APP_PACKAGE, getActivity().getPackageName());
		}
		intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
		startActivity(intent);
	}

	private void onPauseNotificationsClick(boolean fromSwitch){
		long time=AccountSessionManager.get(accountID).getLocalPreferences().getNotificationsPauseEndTime();
		if(time>System.currentTimeMillis() && fromSwitch){
			resumePausedNotifications();
			return;
		}
		int[] durationOptions={
				1800,
				3600,
				12*3600,
				24*3600,
				3*24*3600,
				7*24*3600
		};
		int[] selectedOption={0};
		AlertDialog alert=new M3AlertDialogBuilder(getActivity())
				.setTitle(R.string.pause_all_notifications_title)
				.setSupportingText(time>System.currentTimeMillis() ? getString(R.string.pause_notifications_ends, UiUtils.formatRelativeTimestampAsMinutesAgo(getActivity(), Instant.ofEpochMilli(time), false)) : null)
				.setSingleChoiceItems((String[])Arrays.stream(durationOptions).mapToObj(d->UiUtils.formatDuration(getActivity(), d)).toArray(String[]::new), -1, (dlg, item)->{
					if(selectedOption[0]==0){
						((AlertDialog)dlg).getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);
					}
					selectedOption[0]=durationOptions[item];
				})
				.setPositiveButton(R.string.ok, (dlg, item)->AccountSessionManager.get(accountID).getLocalPreferences().setNotificationsPauseEndTime(System.currentTimeMillis()+selectedOption[0]*1000L))
				.setNegativeButton(R.string.cancel, null)
				.show();
		alert.setOnDismissListener(dialog->updatePauseItem());
		alert.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
	}

	private void onNotificationsPolicyClick(ListItem<?> item_){
		String[] items=Stream.of(
				R.string.notifications_policy_anyone,
				R.string.notifications_policy_followed,
				R.string.notifications_policy_follower,
				R.string.notifications_policy_no_one
		).map(this::getString).toArray(String[]::new);
		int[] selectedItem={getPushSubscription().policy.ordinal()};
		new M3AlertDialogBuilder(getActivity())
				.setTitle(R.string.settings_notifications_policy)
				.setSingleChoiceItems(items, selectedItem[0], (dlg, which)->selectedItem[0]=which)
				.setPositiveButton(R.string.ok, (dlg, which)->{
					PushSubscription.Policy prevValue=getPushSubscription().policy;
					PushSubscription.Policy newValue=PushSubscription.Policy.values()[selectedItem[0]];
					if(prevValue==newValue)
						return;
					getPushSubscription().policy=newValue;
					updatePolicyItem(prevValue);
					needUpdateNotificationSettings=true;
				})
				.setNegativeButton(R.string.cancel, null)
				.show();
	}

	private void updatePolicyItemSubtitle(){
		policyItem.subtitleRes=switch(getPushSubscription().policy){
			case ALL -> R.string.notifications_policy_anyone;
			case FOLLOWED -> R.string.notifications_policy_followed;
			case FOLLOWER -> R.string.notifications_policy_follower;
			case NONE -> R.string.notifications_policy_no_one;
		};
	}

	private void updatePolicyItem(PushSubscription.Policy prevValue){
		updatePolicyItemSubtitle();
		rebindItem(policyItem);
		if(pushSubscription.policy==PushSubscription.Policy.NONE || prevValue==PushSubscription.Policy.NONE){
			boolean pushAvailable=PushSubscriptionManager.arePushNotificationsAvailable() || useUnifiedPush;
			boolean enable=prevValue==PushSubscription.Policy.NONE && areNotificationsAllowed() && pushAvailable;
			for(CheckableListItem<Void> item:typeItems){
				item.checked=prevValue==PushSubscription.Policy.NONE;
				item.isEnabled=enable;
				rebindItem(item);
			}
		}
	}

	private void updatePauseItem(){
		long time=AccountSessionManager.get(accountID).getLocalPreferences().getNotificationsPauseEndTime();
		if(time<System.currentTimeMillis()){
			pauseItem.subtitle=getString(R.string.pause_notifications_off);
			pauseItem.checked=false;
		}else{
			pauseItem.subtitle=getString(R.string.pause_notifications_ends, UiUtils.formatRelativeTimestampAsMinutesAgo(getActivity(), Instant.ofEpochMilli(time), false));
			pauseItem.checked=true;
		}
		rebindItem(pauseItem);
		updateBanner();
	}

	private void updateBanner(){
		if(bannerAdapter==null)
			return;
		long pauseTime=AccountSessionManager.get(accountID).getLocalPreferences().getNotificationsPauseEndTime();
		if(!areNotificationsAllowed()){
			bannerAdapter.setVisible(true);
			bannerIcon.setImageResource(R.drawable.ic_fluent_alert_badge_24_regular);
			bannerText.setText(R.string.notifications_disabled_in_system);
			bannerButton.setText(R.string.open_system_notification_settings);
			bannerButton.setOnClickListener(v->openSystemNotificationSettings());
		}else if(BuildConfig.BUILD_TYPE.equals("fdroidRelease") && !useUnifiedPush){
			bannerAdapter.setVisible(true);
			bannerIcon.setImageResource(R.drawable.ic_fluent_warning_24_filled);
			bannerTitle.setVisibility(View.VISIBLE);
			bannerTitle.setText(R.string.mo_settings_unifiedpush_warning);
			bannerText.setText(R.string.mo_settings_unifiedpush_warning_disabled);
			bannerButton.setText(R.string.mo_settings_unifiedpush_enable);
			bannerButton.setOnClickListener(v->onUnifiedPushClick());
		}else if(useUnifiedPush && !hasAnyUnifiedPushDistrib) {
			bannerAdapter.setVisible(true);
			bannerIcon.setImageResource(R.drawable.ic_fluent_warning_24_filled);
			bannerTitle.setVisibility(View.VISIBLE);
			bannerTitle.setText(R.string.mo_settings_unifiedpush_warning);
			bannerText.setText(R.string.mo_settings_unifiedpush_warning_no_distributors);
			bannerButton.setText(R.string.info);
			bannerButton.setOnClickListener(v->UiUtils.launchWebBrowser(getContext(), "https://unifiedpush.org/"));
		}else if(pauseTime>System.currentTimeMillis()){
			bannerAdapter.setVisible(true);
			bannerIcon.setImageResource(R.drawable.ic_fluent_alert_snooze_24_regular);
			bannerText.setText(getString(R.string.pause_notifications_banner, UiUtils.formatRelativeTimestampAsMinutesAgo(getActivity(), Instant.ofEpochMilli(pauseTime), false)));
			bannerButton.setText(R.string.resume_notifications_now);
			bannerButton.setOnClickListener(v->resumePausedNotifications());
		}else{
			bannerAdapter.setVisible(false);
		}
	}

	private String getUnifiedPushStatusSummary(){
		String distributor=UnifiedPushHelper.getActiveDistributorName(getContext());
		String distributorLabel=distributor!=null ? distributor : getString(R.string.ra_unifiedpush_not_selected);
		AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
		boolean active=UnifiedPushHelper.isAccountSubscriptionActive(session);
		String subStatus=getString(active ? R.string.ra_unifiedpush_sub_active : R.string.ra_unifiedpush_sub_inactive);
		String summary=getString(R.string.ra_unifiedpush_status_summary, distributorLabel, subStatus);
		String lastError=session!=null ? session.getPushSubscriptionManager().getLastRegistrationError() : null;
		if(!TextUtils.isEmpty(lastError)){
			summary+="\n"+getString(R.string.ra_unifiedpush_last_error, lastError);
		}
		return summary;
	}

	private void onUnifiedPushStatusClick(ListItem<?> item){
		AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
		String lastError=session!=null ? session.getPushSubscriptionManager().getLastRegistrationError() : null;
		if(!TextUtils.isEmpty(lastError) && getActivity()!=null){
			new M3AlertDialogBuilder(getActivity())
					.setTitle(R.string.ra_unifiedpush_status)
					.setMessage(getUnifiedPushStatusSummary())
					.setPositiveButton(R.string.ok, null)
					.show();
		}else{
			updateUnifiedPushStatus();
		}
	}

	private void updateUnifiedPushStatus(){
		if(unifiedPushStatusItem==null || getContext()==null)
			return;
		useUnifiedPush=UnifiedPushHelper.isUnifiedPushEnabled(getContext());
		unifiedPushStatusItem.subtitle=getUnifiedPushStatusSummary();
		rebindItem(unifiedPushStatusItem);
		if(reregisterPushItem!=null){
			reregisterPushItem.isEnabled=useUnifiedPush;
			rebindItem(reregisterPushItem);
		}
	}

	private void onReregisterPushClick(ListItem<?> item){
		AccountSession session=AccountSessionManager.getInstance().tryGetAccount(accountID);
		if(session==null || !UnifiedPushHelper.isUnifiedPushEnabled(getContext())){
			Toast.makeText(getActivity(), R.string.ra_reregister_push_not_enabled, Toast.LENGTH_SHORT).show();
			return;
		}
		autoRegistrationAttempted=true;
		UnifiedPushHelper.reregisterAccount(getContext(), session, success->{
			if(getActivity()==null)
				return;
			Toast.makeText(getActivity(), success ? R.string.ra_reregister_push_success : R.string.ra_reregister_push_failed, Toast.LENGTH_SHORT).show();
			updateUnifiedPushStatus();
			updateNotificationControlsState();
			if(itemsAdapter!=null)
				itemsAdapter.notifyDataSetChanged();
		});
	}

	private void onUnifiedPushClick(){
		if(!useUnifiedPush){
			List<String> distributors = UnifiedPush.getDistributors(getContext());
			showUnifiedPushRegisterDialog(distributors);
			return;
		}
		UnifiedPushHelper.unregisterAllAccounts(getContext());
		useUnifiedPush = false;
		autoRegistrationAttempted=false;
		updateUnifiedPushStatus();
		updateNotificationControlsState();
		updateBanner();
		if(itemsAdapter!=null)
			itemsAdapter.notifyDataSetChanged();
	}

	private void showUnifiedPushRegisterDialog(List<String> distributors){
		new M3AlertDialogBuilder(getContext()).setTitle(R.string.sk_settings_unifiedpush_choose).setItems(distributors.toArray(String[]::new),
				(dialog, which)->{
					String userDistrib = distributors.get(which);
					UnifiedPush.saveDistributor(getContext(), userDistrib);
					useUnifiedPush = true;
					autoRegistrationAttempted=true;
					UnifiedPushHelper.registerAllAccounts(getContext());
					updateUnifiedPushStatus();
					updateNotificationControlsState();
					updateBanner();
					if(itemsAdapter!=null)
						itemsAdapter.notifyDataSetChanged();
				}).setOnCancelListener(d->rebindItem(unifiedPushItem)).show();
	}

	@Override
	public Uri getWebUri(Uri.Builder base) {
		return base.path("/settings/preferences/notifications").build();
	}
}
