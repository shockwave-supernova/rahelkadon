package org.joinmastodon.android.utils;

import android.net.Uri;
import android.text.TextUtils;
import android.util.Patterns;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;

public final class UrlSanitizer{
	private static final Set<String> EXACT_TRACKING_PARAMS=new HashSet<>(Arrays.asList(
			"fbclid", "gclid", "dclid", "yclid", "msclkid", "mibexid",
			"mc_cid", "mc_eid", "si", "igsh", "igshid",
			"ref", "ref_src", "ref_url", "ref_share", "share_id",
			"feature", "twclid", "gbraid", "wbraid",
			"oly_anon_id", "oly_enc_id", "_openstat",
			"vero_conv", "vero_id", "wickedid", "__s",
			"rb_clickid", "s_cid", "ml_subscriber", "ml_subscriber_hash",
			"_hsenc", "__hssc", "__hstc", "__hsfp", "hsctatracking",
			"ad_id", "adset_id", "campaign_id", "ad_name", "adset_name", "campaign_name", "placement"
	));

	private static final Set<String> TWITTER_TRACKING_PARAMS=new HashSet<>(Arrays.asList("s", "t"));

	private UrlSanitizer(){}

	@NonNull
	public static String sanitizeUrl(@Nullable String url){
		if(TextUtils.isEmpty(url))
			return "";
		Uri uri;
		try{
			uri=Uri.parse(url);
		}catch(Exception e){
			return url;
		}
		if(uri==null || !uri.isHierarchical() || TextUtils.isEmpty(uri.getEncodedQuery()))
			return url;

		String host=uri.getHost();
		boolean isTwitterHost=isTwitterDomain(host);
		Set<String> names=uri.getQueryParameterNames();
		boolean changed=false;
		for(String name : names){
			if(isTrackingParam(name, isTwitterHost)){
				changed=true;
				break;
			}
		}
		if(!changed)
			return url;

		Uri.Builder builder=uri.buildUpon().clearQuery();
		for(String name : names){
			if(!isTrackingParam(name, isTwitterHost)){
				for(String value : uri.getQueryParameters(name)){
					builder.appendQueryParameter(name, value);
				}
			}
		}
		return builder.build().toString();
	}

	@NonNull
	public static String sanitizeText(@Nullable String text){
		if(TextUtils.isEmpty(text))
			return "";
		Matcher matcher=Patterns.WEB_URL.matcher(text);
		StringBuffer sb=new StringBuffer();
		while(matcher.find()){
			String matched=matcher.group();
			String cleaned=sanitizeUrl(matched);
			matcher.appendReplacement(sb, Matcher.quoteReplacement(cleaned));
		}
		matcher.appendTail(sb);
		return sb.toString();
	}

	private static boolean isTwitterDomain(@Nullable String host){
		if(TextUtils.isEmpty(host))
			return false;
		String lower=host.toLowerCase(Locale.ROOT);
		return lower.equals("x.com") || lower.endsWith(".x.com")
				|| lower.equals("twitter.com") || lower.endsWith(".twitter.com")
				|| lower.equals("fxtwitter.com") || lower.endsWith(".fxtwitter.com")
				|| lower.equals("vxtwitter.com") || lower.endsWith(".vxtwitter.com");
	}

	private static boolean isTrackingParam(@Nullable String paramName, boolean isTwitterHost){
		if(TextUtils.isEmpty(paramName))
			return false;
		String lower=paramName.toLowerCase(Locale.ROOT);
		if(lower.startsWith("utm_") || lower.startsWith("oft_"))
			return true;
		if(EXACT_TRACKING_PARAMS.contains(lower))
			return true;
		return isTwitterHost && TWITTER_TRACKING_PARAMS.contains(lower);
	}
}
