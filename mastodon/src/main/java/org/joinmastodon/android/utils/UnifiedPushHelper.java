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

import org.joinmastodon.android.E;
import org.joinmastodon.android.api.PushSubscriptionManager;
import org.joinmastodon.android.api.requests.instance.GetInstance;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.api.session.AccountSessionManager;
import org.joinmastodon.android.events.PushSubscriptionUpdatedEvent;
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
		String normalized = vapidKey.replaceAll("\\s+", "")
				.replace('+', '-')
				.replace('/', '_')
				.replaceAll("=+$", "");
		if (normalized.isEmpty() || !normalized.matches("^[A-Za-z0-9_-]{87}$"))
			return null;
		return normalized;
	}

	@Nullable
	public static String resolveVapidKey(@NonNull AccountSession accountSession) {
		Instance instance = AccountSessionManager.getInstance().getInstanceInfo(accountSession.domain);
		if (instance != null) {
			if (instance.v2 != null && instance.v2.configuration != null
					&& instance.v2.configuration.vapid != null) {
				String key = normalizeVapidKey(instance.v2.configuration.vapid.publicKey);
				if (key != null)
					return key;
			}
			if (instance.configuration != null && instance.configuration.vapid != null) {
				String key = normalizeVapidKey(instance.configuration.vapid.publicKey);
				if (key != null)
					return key;
			}
			if (instance.pleroma != null) {
				String key = normalizeVapidKey(instance.pleroma.vapidPublicKey);
				if (key != null)
					return key;
			}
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
		return !TextUtils.isEmpty(UnifiedPush.getAckDistributor(context))
				|| !TextUtils.isEmpty(UnifiedPush.getSavedDistributor(context));
	}

	@Nullable
	public static String getActiveDistributorPackage(@NonNull Context context) {
		String pkg = UnifiedPush.getAckDistributor(context);
		if (TextUtils.isEmpty(pkg))
			pkg = UnifiedPush.getSavedDistributor(context);
		return TextUtils.isEmpty(pkg) ? null : pkg;
	}

	@Nullable
	public static String getActiveDistributorName(@NonNull Context context) {
		String pkg = getActiveDistributorPackage(context);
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

	private static boolean safeRegisterUnifiedPush(@NonNull Context appContext, @NonNull AccountSession accountSession, @NonNull String accountLabel, @Nullable String vapidKey) {
		String normalizedVapid = normalizeVapidKey(vapidKey);
		try {
			UnifiedPush.register(appContext, accountSession.getID(), accountLabel, normalizedVapid);
			return true;
		} catch (Exception e) {
			Log.w(TAG, "UnifiedPush.register failed with VAPID key for " + accountSession.domain + ", retrying without VAPID", e);
			if (normalizedVapid != null) {
				try {
					UnifiedPush.register(appContext, accountSession.getID(), accountLabel, null);
					return true;
				} catch (Exception e2) {
					Log.e(TAG, "UnifiedPush.register failed without VAPID for " + accountSession.domain, e2);
					accountSession.getPushSubscriptionManager().setLastRegistrationError(
							e2.getMessage() != null ? e2.getMessage() : e2.getClass().getSimpleName());
					return false;
				}
			}
			accountSession.getPushSubscriptionManager().setLastRegistrationError(
					e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
			return false;
		}
	}

	private static void fetchVapidKeyAndRegister(@NonNull Context appContext, @NonNull AccountSession accountSession, @NonNull String accountLabel, @Nullable Consumer<Boolean> onResult) {
		Handler mainHandler = new Handler(Looper.getMainLooper());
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
						if (fetchedKey != null) {
							boolean ok = safeRegisterUnifiedPush(appContext, accountSession, accountLabel, fetchedKey);
							if (onResult != null)
								mainHandler.post(() -> onResult.accept(ok));
							return;
						}
						fetchV1VapidKeyAndRegister(appContext, accountSession, accountLabel, onResult);
					}

					@Override
					public void onError(ErrorResponse error) {
						Log.w(TAG, "Failed to fetch /api/v2/instance VAPID key for " + accountSession.domain + ", trying /api/v1/instance");
						fetchV1VapidKeyAndRegister(appContext, accountSession, accountLabel, onResult);
					}
				})
				.execNoAuth(accountSession.domain);
	}

	private static void fetchV1VapidKeyAndRegister(@NonNull Context appContext, @NonNull AccountSession accountSession, @NonNull String accountLabel, @Nullable Consumer<Boolean> onResult) {
		Handler mainHandler = new Handler(Looper.getMainLooper());
		new GetInstance()
				.setCallback(new Callback<>() {
					@Override
					public void onSuccess(Instance v1) {
						String fetchedKey = null;
						if (v1 != null) {
							if (v1.configuration != null && v1.configuration.vapid != null)
								fetchedKey = normalizeVapidKey(v1.configuration.vapid.publicKey);
							if (fetchedKey == null && v1.pleroma != null)
								fetchedKey = normalizeVapidKey(v1.pleroma.vapidPublicKey);
							Instance existing = AccountSessionManager.getInstance().getInstanceInfo(accountSession.domain);
							if (existing != null) {
								if (v1.configuration != null && v1.configuration.vapid != null) {
									if (existing.configuration == null)
										existing.configuration = v1.configuration;
									else
										existing.configuration.vapid = v1.configuration.vapid;
								}
								if (v1.pleroma != null && !TextUtils.isEmpty(v1.pleroma.vapidPublicKey)) {
									if (existing.pleroma == null)
										existing.pleroma = v1.pleroma;
									else
										existing.pleroma.vapidPublicKey = v1.pleroma.vapidPublicKey;
								}
							}
						}
						if (fetchedKey == null)
							fetchedKey = resolveVapidKey(accountSession);
						boolean ok = safeRegisterUnifiedPush(appContext, accountSession, accountLabel, fetchedKey);
						if (onResult != null)
							mainHandler.post(() -> onResult.accept(ok));
					}

					@Override
					public void onError(ErrorResponse error) {
						Log.w(TAG, "Failed to fetch /api/v1/instance VAPID key for " + accountSession.domain + ", registering with fallback");
						boolean ok = safeRegisterUnifiedPush(appContext, accountSession, accountLabel, resolveVapidKey(accountSession));
						if (onResult != null)
							mainHandler.post(() -> onResult.accept(ok));
					}
				})
				.execNoAuth(accountSession.domain);
	}

	public static void reregisterAccount(@NonNull Context context, @NonNull AccountSession accountSession, @Nullable Consumer<Boolean> onResult) {
		Handler mainHandler = new Handler(Looper.getMainLooper());
		if (!isUnifiedPushEnabled(context)) {
			if (onResult != null)
				mainHandler.post(() -> onResult.accept(false));
			return;
		}
		accountSession.getPushSubscriptionManager().clearLastRegistrationError();
		Context appContext = context.getApplicationContext();
		String accountLabel = accountSession.self != null ? accountSession.self.fqn : accountSession.getID();
		String vapidKey = resolveVapidKey(accountSession);
		if (vapidKey != null) {
			boolean ok = safeRegisterUnifiedPush(appContext, accountSession, accountLabel, vapidKey);
			if (onResult != null)
				mainHandler.post(() -> onResult.accept(ok));
			return;
		}
		fetchVapidKeyAndRegister(appContext, accountSession, accountLabel, onResult);
	}

	public static boolean hasAnyDistributorInstalled(@NonNull Context context) {
		return !UnifiedPush.getDistributors(context).isEmpty();
	}

	public static void registerAccount(@NonNull Context context, @NonNull AccountSession accountSession) {
		Context appContext = context.getApplicationContext();
		PushSubscription sub = accountSession.pushSubscription;
		String accountLabel = accountSession.self != null ? accountSession.self.fqn : accountSession.getID();

		if (sub != null && Boolean.FALSE.equals(sub.standard) && !TextUtils.isEmpty(sub.endpoint)) {
			safeRegisterUnifiedPush(appContext, accountSession, accountLabel, null);
			return;
		}

		String vapidKey = resolveVapidKey(accountSession);
		if (vapidKey != null) {
			safeRegisterUnifiedPush(appContext, accountSession, accountLabel, vapidKey);
			return;
		}

		fetchVapidKeyAndRegister(appContext, accountSession, accountLabel, null);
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
			PushSubscriptionManager psm = accountSession.getPushSubscriptionManager();
			psm.clearUnifiedPushEndpoint();
			psm.clearLastRegistrationError();
			if (accountSession.pushSubscription != null
					&& !TextUtils.isEmpty(accountSession.pushSubscription.endpoint)
					&& !accountSession.pushSubscription.endpoint.startsWith("https://app.joinmastodon.org/relay-to/fcm/")) {
				accountSession.pushSubscription.endpoint = null;
			}
			E.post(new PushSubscriptionUpdatedEvent(accountSession.getID(), false, null));
		}
		UnifiedPush.removeDistributor(context);
		AccountSessionManager.getInstance().writeAccountsFile();
		if (PushSubscriptionManager.isFcmAvailable()) {
			for (AccountSession accountSession : AccountSessionManager.getInstance().getLoggedInAccounts()) {
				accountSession.getPushSubscriptionManager().registerAccountForPush(accountSession.pushSubscription);
			}
		}
	}
}
