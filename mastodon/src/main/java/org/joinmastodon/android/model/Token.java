package org.joinmastodon.android.model;

import org.joinmastodon.android.api.RequiredField;

public class Token extends BaseModel{

	@RequiredField
	public String accessToken;

	public String tokenType;

	public String scope;

	@RequiredField
	public long createdAt;
}
