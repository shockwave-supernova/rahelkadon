package org.joinmastodon.android.model;

import android.net.Uri;
import android.text.TextUtils;

import androidx.annotation.Nullable;

import org.joinmastodon.android.api.ObjectValidationException;
import org.parceler.Parcel;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;

@Parcel
public class Account extends BaseModel implements Searchable{

	public String id;

	public String username;

	public String acct;

	public String url;

	public String displayName;

	public String note;

	public String avatar;

	public String avatarStatic;

	public String header;

	public String headerStatic;

	public boolean locked;

	public List<Emoji> emojis;

	public boolean discoverable;

	public Instant createdAt;

	public LocalDate lastStatusAt;

	public long statusesCount;

	public long followersCount;

	public long followingCount;

	public Account moved;

	public List<AccountField> fields;

	public boolean bot;

	public Source source;

	public boolean suspended;

	public Instant muteExpiresAt;
	public boolean noindex;

	public List<Role> roles;

	public @Nullable String fqn;

	@Override
	public String getQuery() {
		return url;
	}

	@Parcel
	public static class Role {
		public String name;

		public String color;
	}

	@Override
	public void postprocess() throws ObjectValidationException{
		super.postprocess();
		if(fields!=null){
			for(AccountField f:fields)
				f.postprocess();
		}else{
			fields=Collections.emptyList();
		}
		if(emojis!=null){
			for(Emoji e:emojis)
				e.postprocess();
		}else{
			emojis=Collections.emptyList();
		}
		if(moved!=null)
			moved.postprocess();
		if(fqn==null) fqn=getFullyQualifiedName();
		if(id==null) id="";
		if(username==null) username="";
		if(TextUtils.isEmpty(displayName))
			displayName=!TextUtils.isEmpty(username) ? username : "";
		if(acct==null) acct="";
		if(url==null) url="";
		if(note==null) note="";
		if(avatar==null) avatar="";
	}

	public boolean isLocal(){
		return !acct.contains("@");
	}

	public String getDomain(){
		String[] parts=acct.split("@", 2);
		return parts.length==1 ? null : parts[1];
	}

	public String getDomainFromURL() {
		return Uri.parse(url).getHost();
	}

	public String getDisplayUsername(){
		return '@'+acct;
	}

	public String getShortUsername() {
		return '@'+acct.split("@")[0];
	}

	public String getFullyQualifiedName() {
		if (TextUtils.isEmpty(acct))
			return "";
		return fqn != null ? fqn : acct.split("@")[0] + "@" + getDomainFromURL();
	}

	public String getDisplayName(){
		return '\u2068'+displayName+'\u2069';
	}

	@Override
	public String toString(){
		return "Account{"+
				"id='"+id+'\''+
				", username='"+username+'\''+
				", acct='"+acct+'\''+
				", url='"+url+'\''+
				", displayName='"+displayName+'\''+
				", note='"+note+'\''+
				", avatar='"+avatar+'\''+
				", avatarStatic='"+avatarStatic+'\''+
				", header='"+header+'\''+
				", headerStatic='"+headerStatic+'\''+
				", locked="+locked+
				", emojis="+emojis+
				", discoverable="+discoverable+
				", createdAt="+createdAt+
				", lastStatusAt="+lastStatusAt+
				", statusesCount="+statusesCount+
				", followersCount="+followersCount+
				", followingCount="+followingCount+
				", moved="+moved+
				", fields="+fields+
				", bot="+bot+
				", source="+source+
				", suspended="+suspended+
				", muteExpiresAt="+muteExpiresAt+
				", noindex="+noindex+
				'}';
	}
}
