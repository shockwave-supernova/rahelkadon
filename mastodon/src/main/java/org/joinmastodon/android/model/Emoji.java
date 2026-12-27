package org.joinmastodon.android.model;

import org.joinmastodon.android.api.RequiredField;
import org.parceler.Parcel;

@Parcel
public class Emoji extends BaseModel{

	@RequiredField
	public String shortcode;

	@RequiredField
	public String url;

	@RequiredField
	public String staticUrl;

	@RequiredField
	public boolean visibleInPicker;

	public String category;

	public Emoji() {}

	public Emoji(String shortcode, String url, String staticUrl) {
		this.shortcode = shortcode.replaceAll(":", "");
		this.url = url;
		this.staticUrl = staticUrl;
	}

	public String getUrl(boolean playGifs){
		String idealUrl=playGifs ? url : staticUrl;
		if(idealUrl==null) return url==null ? staticUrl : url;
		return idealUrl;
	}

	@Override
	public String toString(){
		return "Emoji{"+
				"shortcode='"+shortcode+'\''+
				", url='"+url+'\''+
				", staticUrl='"+staticUrl+'\''+
				", visibleInPicker="+visibleInPicker+
				", category='"+category+'\''+
				'}';
	}
}
