package org.joinmastodon.android.events;

public class PushSubscriptionUpdatedEvent{
	public final String accountID;
	public final boolean success;
	public final String errorMessage;

	public PushSubscriptionUpdatedEvent(String accountID, boolean success, String errorMessage){
		this.accountID=accountID;
		this.success=success;
		this.errorMessage=errorMessage;
	}
}
