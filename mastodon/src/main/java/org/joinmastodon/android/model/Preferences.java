package org.joinmastodon.android.model;

import com.google.gson.annotations.SerializedName;

public class Preferences extends BaseModel {

    @SerializedName("posting:default:visibility")
    public StatusPrivacy postingDefaultVisibility;

    @SerializedName("posting:default:sensitive")
    public boolean postingDefaultSensitive;

    @SerializedName("posting:default:language")
    public String postingDefaultLanguage;

    @SerializedName("posting:default:quote_policy")
    public String postingDefaultQuotePolicy;

    @SerializedName("reading:expand:media")
    public ExpandMedia readingExpandMedia;

    @SerializedName("reading:expand:spoilers")
    public boolean readingExpandSpoilers;
}
