package org.joinmastodon.android.model;

import com.google.gson.annotations.SerializedName;

import org.joinmastodon.android.api.ObjectValidationException;
import org.joinmastodon.android.api.RequiredField;
import org.joinmastodon.android.utils.UnifiedPushHelper;

import androidx.annotation.NonNull;

public class PushSubscription extends BaseModel implements Cloneable{
	public String id;
	@RequiredField
	public String endpoint;
	public Boolean standard=false;
	@RequiredField
	public Alerts alerts;
	public String serverKey;
	public Policy policy=Policy.ALL;

	public PushSubscription(){}

	@Override
	public void postprocess() throws ObjectValidationException{
		if(standard==null)
			standard=false;
		if(policy==null)
			policy=Policy.ALL;
		if(alerts==null)
			alerts=Alerts.ofAll();
		if(serverKey!=null)
			serverKey=UnifiedPushHelper.normalizeVapidKey(serverKey);
		super.postprocess();
	}

	@Override
	public String toString(){
		return "PushSubscription{"+
				"id='"+id+'\''+
				", endpoint='"+endpoint+'\''+
				", standard="+standard+
				", alerts="+alerts+
				", serverKey='"+serverKey+'\''+
				", policy="+policy+
				'}';
	}

	@NonNull
	@Override
	public PushSubscription clone(){
		PushSubscription copy=(PushSubscription) super.clone();
		copy.alerts=alerts!=null ? alerts.clone() : Alerts.ofAll();
		return copy;
	}

	public static class Alerts implements Cloneable{
		public boolean follow;
		public boolean favourite;
		public boolean reblog;
		public boolean mention;
		public boolean poll;
		public boolean status;
		public boolean update;
		public boolean quote=true;
		public boolean quotedUpdate=true;

		@SerializedName("admin.sign_up")
		public boolean adminSignUp = true;
		@SerializedName("admin.report")
		public boolean adminReport = true;

		public static Alerts ofAll(){
			Alerts alerts=new Alerts();
			alerts.follow=alerts.favourite=alerts.reblog=alerts.mention=alerts.poll=alerts.status=alerts.update=alerts.quote=alerts.quotedUpdate=true;
			return alerts;
		}

		@Override
		public String toString(){
			return "Alerts{"+
					"follow="+follow+
					", favourite="+favourite+
					", reblog="+reblog+
					", mention="+mention+
					", poll="+poll+
					", status="+status+
					", update="+update+
					", quote="+quote+
					", quotedUpdate="+quotedUpdate+
					", adminSignUp="+adminSignUp+
					", adminReport="+adminReport+
					'}';
		}

		@NonNull
		@Override
		public Alerts clone(){
			try{
				return (Alerts) super.clone();
			}catch(CloneNotSupportedException e){
				return null;
			}
		}
	}

	public enum Policy{
		@SerializedName("all")
		ALL,
		@SerializedName("followed")
		FOLLOWED,
		@SerializedName("follower")
		FOLLOWER,
		@SerializedName("none")
		NONE
	}
}
