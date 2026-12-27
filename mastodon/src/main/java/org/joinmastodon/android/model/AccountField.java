package org.joinmastodon.android.model;

import org.joinmastodon.android.api.RequiredField;
import org.joinmastodon.android.ui.text.CustomEmojiSpan;
import org.parceler.Parcel;

import java.time.Instant;
import java.util.ArrayList;

import me.grishka.appkit.imageloader.requests.UrlImageLoaderRequest;

@Parcel
public class AccountField extends BaseModel{

	@RequiredField
	public String name;

	@RequiredField
	public String value;

	public Instant verifiedAt;

	public transient CharSequence parsedValue, parsedName;
	public transient CustomEmojiSpan[] valueEmojis, nameEmojis;
	public transient ArrayList<UrlImageLoaderRequest> emojiRequests;

	@Override
	public String toString(){
		return "AccountField{"+
				"name='"+name+'\''+
				", value='"+value+'\''+
				", verifiedAt="+verifiedAt+
				'}';
	}
}
