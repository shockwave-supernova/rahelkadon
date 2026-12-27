package org.joinmastodon.android.utils;

import android.util.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class StatusTextEncoder {
	private final Function<String, String> fn;

	private final static Pattern EXCLUDE_PATTERN = Pattern.compile("\\s*(?:@([a-zA-Z0-9_]+)(@[a-zA-Z0-9_.-]+)?|#([^\\s.]+))\\s*");

	public StatusTextEncoder(Function<String, String> fn) {
		this.fn = fn;
	}

	public String encode(String content) {
		StringBuilder encodedString = new StringBuilder();

		Matcher m = EXCLUDE_PATTERN.matcher(content);
		int previousEnd = 0;
		while (m.find()) {
			MatchResult res = m.toMatchResult();

			encodedString.append(fn.apply(content.substring(previousEnd, res.start())));
			previousEnd = res.end();

			encodedString.append(res.group());
		}

		encodedString.append(fn.apply(content.substring(previousEnd)));
		return encodedString.toString();
	}

	public Pair<String, List<String>> decode(String content, Pattern regex) {
		Matcher m=regex.matcher(content);
		StringBuilder decodedString=new StringBuilder();
		List<String> decodedParts=new ArrayList<>();
		int previousEnd=0;
		while (m.find()) {
			MatchResult res=m.toMatchResult();

			decodedString.append(content.substring(previousEnd, res.start()));
			previousEnd=res.end();

			String decoded=fn.apply(res.group());
			decodedParts.add(decoded);
			decodedString.append(decoded);
		}
		decodedString.append(content.substring(previousEnd));
		return Pair.create(decodedString.toString(), decodedParts);
	}
}
