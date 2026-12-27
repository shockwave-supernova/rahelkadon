package org.joinmastodon.android.api.requests.statuses;

import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.Log;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.joinmastodon.android.BuildConfig;
import org.joinmastodon.android.api.MastodonAPIController;
import org.joinmastodon.android.model.Status;
import org.joinmastodon.android.model.Translation;

import java.io.IOException;
import java.util.function.Consumer;

import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

public final class LibreTranslateHelper{
	private static final String TAG="LibreTranslateHelper";
	private static final MediaType JSON_TYPE=MediaType.get("application/json; charset=utf-8");

	private LibreTranslateHelper(){}

	public static void translate(String serverUrl, Status status, String targetLang, Consumer<Translation> onSuccess, Runnable onError){
		Handler mainHandler=new Handler(Looper.getMainLooper());
		MastodonAPIController.runInBackground(()->{
			try{
				String endpoint=normalizeEndpoint(serverUrl);
				if(endpoint==null){
					mainHandler.post(onError);
					return;
				}
				Status contentStatus=status.getContentStatus();
				String sourceLang=TextUtils.isEmpty(contentStatus.language) ? "auto" : contentStatus.language;
				String host=Uri.parse(endpoint).getHost();

				Result contentResult=requestTranslation(endpoint, contentStatus.content, sourceLang, targetLang, "html");
				if(contentResult==null || TextUtils.isEmpty(contentResult.translatedText)){
					mainHandler.post(onError);
					return;
				}

				Translation translation=new Translation();
				translation.content=contentResult.translatedText;
				translation.detectedSourceLanguage=!TextUtils.isEmpty(contentResult.detectedLanguage)
						? contentResult.detectedLanguage
						: (!TextUtils.isEmpty(contentStatus.language) ? contentStatus.language : "auto");
				translation.provider=TextUtils.isEmpty(host) ? "LibreTranslate" : "LibreTranslate ("+host+")";

				if(contentStatus.hasSpoiler()){
					Result spoilerResult=requestTranslation(endpoint, contentStatus.spoilerText, sourceLang, targetLang, "text");
					if(spoilerResult!=null && !TextUtils.isEmpty(spoilerResult.translatedText)){
						translation.spoilerText=spoilerResult.translatedText;
					}
				}

				mainHandler.post(()->onSuccess.accept(translation));
			}catch(Exception e){
				Log.w(TAG, "LibreTranslate request failed", e);
				mainHandler.post(onError);
			}
		});
	}

	private static String normalizeEndpoint(String rawUrl){
		if(TextUtils.isEmpty(rawUrl))
			return null;
		String trimmed=rawUrl.trim();
		if(!trimmed.startsWith("http://") && !trimmed.startsWith("https://")){
			trimmed="https://"+trimmed;
		}
		while(trimmed.endsWith("/")){
			trimmed=trimmed.substring(0, trimmed.length()-1);
		}
		if(!trimmed.endsWith("/translate")){
			trimmed+="/translate";
		}
		return trimmed;
	}

	private static Result requestTranslation(String endpoint, String text, String sourceLang, String targetLang, String format) throws IOException{
		JsonObject payload=new JsonObject();
		payload.addProperty("q", text==null ? "" : text);
		payload.addProperty("source", sourceLang);
		payload.addProperty("target", targetLang);
		payload.addProperty("format", format);

		Request req=new Request.Builder()
				.url(endpoint)
				.header("User-Agent", "RahelkadonAndroid/"+BuildConfig.VERSION_NAME)
				.post(RequestBody.create(JSON_TYPE, payload.toString()))
				.build();

		OkHttpClient client=MastodonAPIController.getHttpClient();
		try(Response resp=client.newCall(req).execute()){
			if(!resp.isSuccessful() || resp.body()==null)
				return null;
			JsonObject obj=JsonParser.parseReader(resp.body().charStream()).getAsJsonObject();
			if(!obj.has("translatedText") || obj.get("translatedText").isJsonNull())
				return null;
			Result res=new Result();
			res.translatedText=obj.get("translatedText").getAsString();
			if(obj.has("detectedLanguage") && obj.get("detectedLanguage").isJsonObject()){
				JsonObject det=obj.getAsJsonObject("detectedLanguage");
				if(det.has("language") && !det.get("language").isJsonNull()){
					res.detectedLanguage=det.get("language").getAsString();
				}
			}
			return res;
		}
	}

	private static final class Result{
		String translatedText;
		String detectedLanguage;
	}
}
