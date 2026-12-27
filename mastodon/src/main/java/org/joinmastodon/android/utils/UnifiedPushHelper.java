package org.joinmastodon.android.utils;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.joinmastodon.android.api.requests.instance.GetInstance;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.model.Instance;
import org.joinmastodon.android.model.PushSubscription;
import org.unifiedpush.android.connector.UnifiedPush;

import java.util.function.Consumer;

import me.grishka.appkit.api.Callback;
import me.grishka.appkit.api.ErrorResponse;

public class UnifiedPushHelper {
	private static final String TAG = "UnifiedPushHelper";

	@Nullable
	public static String normalizeVapidKey(@Nullable String vapidKey) {
		if (vapidKey == null)
			return null;
		String normalized = vapidKey.trim().replaceAll("=+$", "");
		return normalized.isEmpty() ? null : normalized;
	}

	@Nullable
	public static String resolveVapidKey(@NonNull AccountSession accountSession) {
		Instance instance = AccountSessionManager.getInstance().getInstanceInfo(accountSession.domain);
		if (instance != null && instance.v2 != null && instance.v2.configuration != null
				&& instance.v2.configuration.vapid != null) {
			String key = normalizeVapidKey(instance.v2.configuration.vapid.publicKey);
			if (key != null)
				return key;
		}
		if (accountSession.app != null) {
			String key = normalizeVapidKey(accountSession.app.vapidKey);
			if (key != null)
				return key;
		}
		if (accountSession.pushSubscription != null) {
			String key = normalizeVapidKey(accountSession.pushSubscription.serverKey);
			if (key != null)
				return key;
		}
		return null;
	}

	public static boolean isUnifiedPushEnabled(@NonNull Context context) {
		return UnifiedPush.getAckDistributor(context) != null;
	}

	@Nullable
	public static String getActiveDistributorName(@NonNull Context context) {
		String pkg = UnifiedPush.getAckDistributor(context);
		if (TextUtils.isEmpty(pkg))
			return null;
		try {
			PackageManager pm = context.getPackageManager();
			ApplicationInfo info = pm.getApplicationInfo(pkg, 0);
			CharSequence label = pm.getApplicationLabel(info);
			if (!TextUtils.isEmpty(label))
				return label.toString();
		} catch (Exception ignored) {}
		return pkg;
	}

	public static boolean isAccountSubscriptionActive(@Nullable AccountSession session) {
		return session != null
				&& session.pushSubscription != null
				&& !TextUtils.isEmpty(session.pushSubscription.endpoint);
	}

	public static void reregisterAccount(@NonNull Context context, @NonNull AccountSession accountSession, @Nullable Consumer<Boolean> onResult) {
		Handler mainHandler = new Handler(Looper.getMainLooper());
		if (!isUnifiedPushEnabled(context)) {
			if (onResult != null)
				mainHandler.post(() -> onResult.accept(false));
			return;
		}
		Context appContext = context.getApplicationContext();
		String accountLabel = accountSession.self != null ? accountSession.self.fqn : accountSession.getID();
		String vapidKey = resolveVapidKey(accountSession);
		if (vapidKey != null) {
			UnifiedPush.register(appContext, accountSession.getID(), accountLabel, vapidKey);
			if (onResult != null)
				mainHandler.post(() -> onResult.accept(true));
			return;
		}
		new GetInstance.V2()
				.setCallback(new Callback<>() {
					@Override
					public void onSuccess(Instance.V2 v2) {
						String fetchedKey = null;
						if (v2 != null) {
							Instance instance = AccountSessionManager.getInstance().getInstanceInfo(accountSession.domain);
							if (instance != null)
								instance.v2 = v2;
							if (v2.configuration != null && v2.configuration.vapid != null) {
								fetchedKey = normalizeVapidKey(v2.configuration.vapid.publicKey);
							}
						}
						UnifiedPush.register(appContext, accountSession.getID(), accountLabel, fetchedKey);
						if (onResult != null)
							mainHandler.post(() -> onResult.accept(true));
					}

					@Override
					public void onError(ErrorResponse error) {
						Log.w(TAG, "Failed to fetch /api/v2/instance VAPID key during re-registration for " + accountSession.domain);
						UnifiedPush.register(appContext, accountSession.getID(), accountLabel, null);
						if (onResult != null)
							mainHandler.post(() -> onResult.accept(false));
					}
				})
				.execNoAuth(accountSession.domain);
	}

	public static boolean hasAnyDistributorInstalled(@NonNull Context context) {
		return !UnifiedPush.getDistributors(context).isEmpty();
	}

	public static void registerAccount(@NonNull Context context, @NonNull AccountSession accountSession) {
		Context appContext = context.getApplicationContext();
		PushSubscription sub = accountSession.pushSubscription;
		String accountLabel = accountSession.self != null ? accountSession.self.fqn : accountSession.getID();

		if (sub != null && Boolean.FALSE.equals(sub.standard)) {

			UnifiedPush.register(
					appContext,
					accountSession.getID(),
					accountLabel,
					null
			);
			return;
		}

		String vapidKey = resolveVapidKey(accountSession);
		if (vapidKey != null) {
			UnifiedPush.register(
					appContext,
					accountSession.getID(),
					accountLabel,
					vapidKey
			);
			return;
		}

		new GetInstance.V2()
				.setCallback(new Callback<>() {
					@Override
					public void onSuccess(Instance.V2 v2) {
						String fetchedKey = null;
						if (v2 != null) {
							Instance instance = AccountSessionManager.getInstance().getInstanceInfo(accountSession.domain);
							if (instance != null)
								instance.v2 = v2;
							if (v2.configuration != null && v2.configuration.vapid != null) {
								fetchedKey = normalizeVapidKey(v2.configuration.vapid.publicKey);
							}
						}
						if (fetchedKey == null) {
							Log.w(TAG, "No VAPID key available for " + accountSession.domain + ", registering without VAPID");
						}
						UnifiedPush.register(
								appContext,
								accountSession.getID(),
								accountLabel,
								fetchedKey
						);
					}

					@Override
					public void onError(ErrorResponse error) {
						Log.w(TAG, "Failed to fetch /api/v2/instance VAPID key for " + accountSession.domain + ", registering without VAPID");
						UnifiedPush.register(
								appContext,
								accountSession.getID(),
								accountLabel,
								null
						);
					}
				})
				.execNoAuth(accountSession.domain);
	}

	public static void registerAllAccounts(@NonNull Context context) {
		for (AccountSession accountSession : AccountSessionManager.getInstance().getLoggedInAccounts()) {
			registerAccount(context, accountSession);
		}
	}

	public static void unregisterAllAccounts(@NonNull Context context) {
		for (AccountSession accountSession : AccountSessionManager.getInstance().getLoggedInAccounts()) {
			UnifiedPush.unregister(
					context,
					accountSession.getID()
			);

			accountSession.getPushSubscriptionManager().registerAccountForPush(null);
		}
	}
}
