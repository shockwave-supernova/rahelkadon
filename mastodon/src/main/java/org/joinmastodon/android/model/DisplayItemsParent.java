package org.joinmastodon.android.model;

public interface DisplayItemsParent{
	String getID();

	default String getAccountID(){
		return null;
	}
}
