package org.joinmastodon.android.model;

import android.text.Html;
import android.util.Log;

import org.joinmastodon.android.api.ObjectValidationException;
import org.joinmastodon.android.api.RequiredField;
import org.joinmastodon.android.model.catalog.CatalogInstance;
import org.parceler.Parcel;

import java.net.IDN;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Parcel
public class Instance extends BaseModel{

	@RequiredField
	public String uri;

	@RequiredField
	public String title;

	public String description;

	public String shortDescription;

	public String email;

	@RequiredField
	public String version;

	public List<String> languages;

	public boolean registrations;

	public boolean approvalRequired;

	public boolean invitesEnabled;

	public Map<String, String> urls;

	public String thumbnail;

	public Account contactAccount;
	public Stats stats;

	public List<Rule> rules;
	public Configuration configuration;

	public int maxTootChars;

	public V2 v2;

	public Pleroma pleroma;

	public PleromaPollLimits pollLimits;

	public transient String normalizedUri;

	@Override
	public void postprocess() throws ObjectValidationException{
		if(uri==null)
			uri="";
		if(title==null)
			title="";
		if(version==null)
			version="";
		super.postprocess();
		if(contactAccount!=null)
			contactAccount.postprocess();
		if(rules==null)
			rules=Collections.emptyList();
		if(shortDescription==null)
			shortDescription="";

		normalizedUri = uri
				.replaceFirst("^https://", "")
				.replaceFirst("/$", "");
	}

	@Override
	public String toString(){
		return "Instance{"+
				"uri='"+uri+'\''+
				", title='"+title+'\''+
				", description='"+description+'\''+
				", shortDescription='"+shortDescription+'\''+
				", email='"+email+'\''+
				", version='"+version+'\''+
				", languages="+languages+
				", registrations="+registrations+
				", approvalRequired="+approvalRequired+
				", invitesEnabled="+invitesEnabled+
				", urls="+urls+
				", thumbnail='"+thumbnail+'\''+
				", contactAccount="+contactAccount+
				'}';
	}

	public CatalogInstance toCatalogInstance(){
		CatalogInstance ci=new CatalogInstance();
		ci.domain=uri;
		ci.normalizedDomain=IDN.toUnicode(uri);
		ci.description=Html.fromHtml(shortDescription).toString().trim();
		if(languages!=null&&languages.size()>0){
			ci.language=languages.get(0);
			ci.languages=languages;
		}else{
			ci.languages=Collections.emptyList();
			ci.language="unknown";
		}
		ci.proxiedThumbnail=thumbnail;
		if(stats!=null)
			ci.totalUsers=stats.userCount;
		return ci;
	}

	public boolean isAkkoma() {
		return version.contains("compatible; Akkoma") || version.contains("compatible; Pleroma");
	}

	public boolean isPixelfed() {
		return version.contains("compatible; Pixelfed");
	}

	public boolean isIceshrimp() {
		return version.contains("compatible; Iceshrimp");
	}

	public boolean isIceshrimpJs() {
		return version.contains("compatible; Iceshrimp ");
	}

	public boolean hasFeature(Feature feature) {
		Optional<List<String>> pleromaFeatures = Optional.ofNullable(pleroma)
				.map(p -> p.metadata)
				.map(m -> m.features);

		return switch (feature) {
			case BUBBLE_TIMELINE -> pleromaFeatures
					.map(f -> f.contains("bubble_timeline"))
					.orElse(false);
			case MACHINE_TRANSLATION -> pleromaFeatures
					.map(f -> f.contains("akkoma:machine_translation"))
					.orElse(false);
		};
	}

	public boolean checkVersion(int major, int minor, int patch) {
		if(version==null || version.isEmpty())
			return false;
		try{
			String coreVersion=version.trim().split("[+\\-\\s]", 2)[0];
			String[] numbers=coreVersion.split("\\.", 3);
			if(numbers.length < 3)
				throw new IllegalArgumentException("Invalid version format. Expected format: major.minor.micro");

			int majorVersion=parseLeadingInt(numbers[0]);
			int minorVersion=parseLeadingInt(numbers[1]);
			int patchVersion=parseLeadingInt(numbers[2]);
			return (majorVersion > major ||
					(majorVersion == major && minorVersion > minor) ||
					(majorVersion == major && minorVersion == minor &&
							patchVersion>= patch));
		} catch(Exception e) {
			Log.w("Instance", "checkVersion: failed to parse " + version + ", " + e);
			return false;
		}
	}

	private static int parseLeadingInt(String part){
		int end=0;
		while(end<part.length() && Character.isDigit(part.charAt(end))){
			end++;
		}
		if(end==0)
			throw new NumberFormatException("For input string: \"" + part + "\"");
		return Integer.parseInt(part.substring(0, end));
	}

	public enum Feature {
		BUBBLE_TIMELINE,
		MACHINE_TRANSLATION
	}

	@Parcel
	public static class Rule{
		public String id;
		public String text;

		public transient CharSequence parsedText;
	}

	@Parcel
	public static class Stats{
		public int userCount;
		public int statusCount;
		public int domainCount;
	}

	@Parcel
	public static class Configuration{
		public StatusesConfiguration statuses;
		public MediaAttachmentsConfiguration mediaAttachments;
		public PollsConfiguration polls;
		public ReactionsConfiguration reactions;
		public V2.VapidConfiguration vapid;
	}

	@Parcel
	public static class StatusesConfiguration{
		public int maxCharacters;
		public int maxMediaAttachments;
		public int charactersReservedPerUrl;
	}

	@Parcel
	public static class MediaAttachmentsConfiguration{
		public List<String> supportedMimeTypes;
		public int imageSizeLimit;
		public int imageMatrixLimit;
		public int videoSizeLimit;
		public int videoFrameRateLimit;
		public int videoMatrixLimit;
	}

	@Parcel
	public static class PollsConfiguration{
		public int maxOptions;
		public int maxCharactersPerOption;
		public long minExpiration;
		public long maxExpiration;
	}

	@Parcel
	public static class ReactionsConfiguration {
		public int maxReactions;
		public String defaultReaction;
	}

	@Parcel
	public static class V2 extends BaseModel {
		public String domain;
		public String title;
		public String version;
		public V2.Configuration configuration;

		@Parcel
		public static class Configuration {
			public TranslationConfiguration translation;
			public VapidConfiguration vapid;
		}

		@Parcel
		public static class TranslationConfiguration{
			public boolean enabled;
		}

		@Parcel
		public static class VapidConfiguration {
			public String publicKey;
		}
	}

	@Parcel
	public static class Pleroma extends BaseModel {
		public Pleroma.Metadata metadata;
		public String vapidPublicKey;

		@Parcel
		public static class Metadata {
			public List<String> features;
			public Pleroma.Metadata.FieldsLimits fieldsLimits;

			@Parcel
			public static class FieldsLimits {
				public long maxFields;
				public long maxRemoteFields;
				public long nameLength;
				public long valueLength;
			}
		}
	}

	@Parcel
	public static class PleromaPollLimits {
		public long maxExpiration;
		public long maxOptionChars;
		public long maxOptions;
		public long minExpiration;
	}
}
