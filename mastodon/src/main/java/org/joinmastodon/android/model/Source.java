package org.joinmastodon.android.model;

import org.joinmastodon.android.api.ObjectValidationException;
import org.joinmastodon.android.api.RequiredField;
import org.parceler.Parcel;

import java.util.Collections;
import java.util.List;

@Parcel
public class Source extends BaseModel{

	@RequiredField
	public String note;

	@RequiredField
	public List<AccountField> fields;

	public StatusPrivacy privacy;

	public boolean sensitive;

	public String language;

	public int followRequestCount;
	public Boolean indexable;
	public boolean hideCollections;
	public String quotePolicy;

	@Override
	public void postprocess() throws ObjectValidationException{
		if(note==null)
			note="";
		if(fields==null)
			fields=Collections.emptyList();
		super.postprocess();
		for(AccountField f:fields)
			f.postprocess();
	}

	@Override
	public String toString(){
		return "Source{"+
				"note='"+note+'\''+
				", fields="+fields+
				", privacy="+privacy+
				", sensitive="+sensitive+
				", language='"+language+'\''+
				", followRequestCount="+followRequestCount+
				", indexable="+indexable+
				", hideCollections="+hideCollections+
				'}';
	}
}
