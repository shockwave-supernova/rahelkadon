package org.joinmastodon.android.utils;

import androidx.annotation.NonNull;

public class Tracking{
	@NonNull
	public static String removeTrackingParameters(@NonNull String url){
		return UrlSanitizer.sanitizeUrl(url);
	}

	public static String cleanUrlsInText(String text){
		return UrlSanitizer.sanitizeText(text);
	}
}
