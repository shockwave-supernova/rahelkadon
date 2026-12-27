package org.joinmastodon.android.model;

import android.content.Context;

import com.google.gson.annotations.SerializedName;

import org.joinmastodon.android.R;
import org.joinmastodon.android.api.RequiredField;
import org.joinmastodon.android.api.session.AccountSession;
import org.joinmastodon.android.ui.utils.UiUtils;

import androidx.annotation.StringRes;

public class PushNotification extends BaseModel{
	public String accessToken;
	public String preferredLocale;
	public String notificationId;
	@RequiredField
	public Type notificationType;
	@RequiredField
	public String icon;
	@RequiredField
	public String title;
	@RequiredField
	public String body;

	public static PushNotification fromNotification(Context context, AccountSession account, Notification notification){
		PushNotification pushNotification = new PushNotification();
		pushNotification.notificationType = notification.type == null ? PushNotification.Type.MENTION : switch(notification.type) {
			case FOLLOW -> PushNotification.Type.FOLLOW;
			case MENTION -> PushNotification.Type.MENTION;
			case REBLOG -> PushNotification.Type.REBLOG;
			case FAVORITE -> PushNotification.Type.FAVORITE;
			case POLL -> PushNotification.Type.POLL;
			case STATUS -> PushNotification.Type.STATUS;
			case UPDATE -> PushNotification.Type.UPDATE;
			case SIGN_UP -> PushNotification.Type.SIGN_UP;
			case REPORT -> PushNotification.Type.REPORT;
			case QUOTE -> PushNotification.Type.QUOTE;
			case QUOTED_UPDATE -> PushNotification.Type.QUOTED_UPDATE;
			case MODERATION_WARNING -> PushNotification.Type.MODERATION_WARNING;
			case SEVERED_RELATIONSHIPS -> PushNotification.Type.SEVERED_RELATIONSHIPS;
			case ANNUAL_REPORT -> PushNotification.Type.ANNUAL_REPORT;

			default -> PushNotification.Type.MENTION;
		};

		int titleRes = notification.type == null ? R.string.notifications : switch(notification.type){
			case FOLLOW -> R.string.user_followed_you;
			case FOLLOW_REQUEST -> R.string.user_sent_follow_request;
			case MENTION -> R.string.sk_notification_mention;
			case REBLOG -> R.string.notification_boosted;
			case FAVORITE -> R.string.user_favorited;
			case POLL -> R.string.poll_ended;
			case STATUS -> R.string.sk_posted;
			case UPDATE -> R.string.sk_post_edited;
			case SIGN_UP -> R.string.sk_signed_up;
			case REPORT -> R.string.sk_reported;
			case QUOTE -> R.string.mo_notification_quoted;
			case QUOTED_UPDATE -> R.string.mo_notification_quoted_update;
			case MODERATION_WARNING -> R.string.mo_notification_moderation_warning;
			case SEVERED_RELATIONSHIPS -> R.string.mo_notification_severed_relationships;
			case ANNUAL_REPORT -> R.string.mo_notification_annual_report;
			default -> R.string.notifications;
		};
		String notificationTitle = context.getString(titleRes);

		String actorName = notification.account != null ? notification.account.displayName : "";
		pushNotification.title = notificationTitle.contains("%s")
				? UiUtils.generateFormattedString(notificationTitle, actorName).toString()
				: notificationTitle;
		if (notification.status != null) {
			pushNotification.icon = notification.status.account != null && notification.status.account.avatarStatic != null
					? notification.status.account.avatarStatic
					: account.getDefaultAvatarUrl();
			pushNotification.body = notification.status.getStrippedText();
		} else {
			pushNotification.icon = account.getDefaultAvatarUrl();
			pushNotification.body = "";
		}
		return pushNotification;
	}

	@Override
	public String toString(){
		return "PushNotification{"+
				"accessToken='"+accessToken+'\''+
				", preferredLocale='"+preferredLocale+'\''+
				", notificationId="+notificationId+
				", notificationType="+notificationType+
				", icon='"+icon+'\''+
				", title='"+title+'\''+
				", body='"+body+'\''+
				'}';
	}

	public enum Type{
		@SerializedName("favourite")
		FAVORITE(R.string.notification_type_favorite),
		@SerializedName("mention")
		MENTION(R.string.notification_type_mention),
		@SerializedName("reblog")
		REBLOG(R.string.notification_type_reblog),
		@SerializedName("follow")
		FOLLOW(R.string.notification_type_follow),
		@SerializedName("poll")
		POLL(R.string.notification_type_poll),
		@SerializedName("status")
		STATUS(R.string.sk_notification_type_status),
		@SerializedName("update")
		UPDATE(R.string.sk_notification_type_update),
		@SerializedName("admin.sign_up")
		SIGN_UP(R.string.sk_sign_ups),
		@SerializedName("admin.report")
		REPORT(R.string.sk_new_reports),
		@SerializedName("quote")
		QUOTE(R.string.mo_notification_type_quote),
		@SerializedName("quoted_update")
		QUOTED_UPDATE(R.string.mo_notification_type_quoted_update),
		@SerializedName("moderation_warning")
		MODERATION_WARNING(R.string.mo_notification_moderation_warning),
		@SerializedName("severed_relationships")
		SEVERED_RELATIONSHIPS(R.string.mo_notification_severed_relationships),
		@SerializedName("annual_report")
		ANNUAL_REPORT(R.string.mo_notification_annual_report);

		@StringRes
		public final int localizedName;

		Type(int localizedName){
			this.localizedName=localizedName;
		}
	}
}
