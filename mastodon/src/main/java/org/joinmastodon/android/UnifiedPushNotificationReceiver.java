package org.joinmastodon.android;

import android.content.Context;
import android.text.TextUtils;
import android.util.Log;

import org.jetbrains.annotations.NotNull;
import org.joinmastodon.android.api.MastodonAPIController;
import org.joinmastodon.android.api.PushSubscriptionManager;
import org.joinmastodon.android.api.requests.notifications.GetNotificationByID;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.events.PushSubscriptionUpdatedEvent;
import org.joinmastodon.android.model.Notification;
import org.joinmastodon.android.model.PaginatedResponse;
import org.joinmastodon.android.model.PushNotification;
import org.joinmastodon.android.utils.UnifiedPushHelper;
import org.unifiedpush.android.connector.FailedReason;
import org.unifiedpush.android.connector.MessagingReceiver;
import org.unifiedpush.android.connector.data.PublicKeySet;
import org.unifiedpush.android.connector.data.PushEndpoint;
import org.unifiedpush.android.connector.data.PushMessage;

import java.util.List;
import java.util.function.Function;

import kotlin.text.Charsets;
import me.grishka.appkit.api.Callback;
import me.grishka.appkit.api.ErrorResponse;

public class UnifiedPushNotificationReceiver extends MessagingReceiver{
	private static final String TAG="UnifiedPushNotificationReceiver";

	public UnifiedPushNotificationReceiver() {
		super();
	}

	@Override
	public void onNewEndpoint(@NotNull Context context, @NotNull PushEndpoint endpoint, @NotNull String instance) {

		Log.d(TAG, "onNewEndpoint: New Endpoint " + endpoint.getUrl() + " for "+ instance);
		AccountSession account = AccountSessionManager.getInstance().tryGetAccount(instance);
		if (account != null) {
			PushSubscriptionManager psm = account.getPushSubscriptionManager();
			PublicKeySet ks = endpoint.getPubKeySet();
			if (ks != null && !TextUtils.isEmpty(ks.getPubKey()) && !TextUtils.isEmpty(ks.getAuth())){
				String p256dh = PushSubscriptionManager.normalizeBase64UrlKey(ks.getPubKey());
				String auth = PushSubscriptionManager.normalizeBase64UrlKey(ks.getAuth());
				psm.saveUnifiedPushEndpoint(endpoint.getUrl(), p256dh, auth, true);
				psm.registerAccountForPush(account.pushSubscription, true, endpoint.getUrl(), p256dh, auth);
			} else {
				psm.saveUnifiedPushEndpoint(endpoint.getUrl(), null, null, true);
				psm.registerAccountForPush(account.pushSubscription, endpoint.getUrl());
			}
		}
	}

	@Override
	public void onRegistrationFailed(@NotNull Context context, @NotNull FailedReason reason, @NotNull String instance) {

		Log.e(TAG, "onRegistrationFailed: " + instance + " reason=" + reason);

		AccountSession account = AccountSessionManager.getInstance().tryGetAccount(instance);
		if (account != null) {
			account.getPushSubscriptionManager().setLastRegistrationError("UnifiedPush: " + reason.name());
			if (!UnifiedPushHelper.isUnifiedPushEnabled(context) && PushSubscriptionManager.isFcmAvailable()) {
				account.getPushSubscriptionManager().registerAccountForPush(account.pushSubscription);
			}
		}
	}

	@Override
	public void onUnregistered(@NotNull Context context, @NotNull String instance) {

		Log.d(TAG, "onUnregistered: " + instance);

		AccountSession account = AccountSessionManager.getInstance().tryGetAccount(instance);
		if (account != null) {
			account.getPushSubscriptionManager().clearUnifiedPushEndpoint();
			if (account.pushSubscription != null
					&& !TextUtils.isEmpty(account.pushSubscription.endpoint)
					&& !account.pushSubscription.endpoint.startsWith("https://app.joinmastodon.org/relay-to/fcm/")) {
				account.pushSubscription.endpoint = null;
				AccountSessionManager.getInstance().writeAccountsFile();
			}
			E.post(new PushSubscriptionUpdatedEvent(account.getID(), false, null));
			if (!UnifiedPushHelper.isUnifiedPushEnabled(context) && PushSubscriptionManager.isFcmAvailable()) {
				account.getPushSubscriptionManager().registerAccountForPush(account.pushSubscription);
			}
		}
	}

	@Override
	public void onMessage(@NotNull Context context, @NotNull PushMessage message, @NotNull String instance) {
		Log.d(TAG, "New message for " + instance);

		AccountSession account = AccountSessionManager.getInstance().tryGetAccount(instance);

		if (account == null)
		    return;

		if (message.getDecrypted()) {

			Log.d(TAG, "Push message correctly decrypted");
			PushNotification pn = null;
			try {
				pn = MastodonAPIController.gson.fromJson(new String(message.getContent(), Charsets.UTF_8), PushNotification.class);
			} catch (Exception e) {
				Log.w(TAG, "Failed to parse decrypted push notification payload", e);
			}
			if (pn == null || TextUtils.isEmpty(pn.notificationId)) {
				fetchOneNotification(context, account, (notif) -> () -> new PushNotificationReceiver().notifyUnifiedPush(context, account, notif));
				return;
			}
			final PushNotification finalPn = pn;
			new GetNotificationByID(finalPn.notificationId)
					.setCallback(new Callback<>(){
						@Override
						public void onSuccess(org.joinmastodon.android.model.Notification result){
							MastodonAPIController.runInBackground(()->new PushNotificationReceiver().notify(context, finalPn, instance, result));
						}

						@Override
						public void onError(ErrorResponse error){
							MastodonAPIController.runInBackground(()-> new PushNotificationReceiver().notify(context, finalPn, instance, null));
						}
					})
					.exec(instance);
		} else {

			Log.d(TAG, "Server doesn't support standard webpush, fetching one notification");
			fetchOneNotification(context, account, (notif) -> () -> new PushNotificationReceiver().notifyUnifiedPush(context, account, notif));
		}
	}

	private void fetchOneNotification(@NotNull Context context, @NotNull AccountSession account, @NotNull Function<Notification, Runnable> callback) {
		account.getCacheController().getNotifications(null, 1, false, false, true, new Callback<>(){
			@Override
			public void onSuccess(PaginatedResponse<List<Notification>> result){
				result.items
						.stream()
						.findFirst()
						.ifPresent(value->MastodonAPIController.runInBackground(callback.apply(value)));
			}

			@Override
			public void onError(ErrorResponse error){

			}
		});
	}
}
