package dev.headmoji.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** What tab completion offers, and in which order the client lists it. */
public final class Completions {
	private Completions() {
	}

	/**
	 * The client sorts completions by name, but lists those that match what was typed in the same case first. So when an emoji
	 * would be listed before a more important one with the same beginning, it is offered capitalised and lands below it:
	 * ":hea" gives :heart: before :Headache:. Codes are read ignoring case, so both work.
	 *
	 * @param codes the most important first
	 */
	public static List<String> ranked(Collection<String> codes) {
		List<String> order = List.copyOf(codes);
		Map<String, Integer> rank = new HashMap<>();
		for (String code : order) rank.putIfAbsent(code, rank.size());
		Set<String> demoted = new HashSet<>();
		for (int length = 2; length <= 12; length++) {
			Map<String, String> best = new HashMap<>();
			for (String code : rank.keySet()) {
				if (code.length() >= length) best.merge(code.substring(0, length), code, (a, b) -> rank.get(a) <= rank.get(b) ? a : b);
			}
			for (String code : rank.keySet()) {
				if (code.length() < length) continue;
				String first = best.get(code.substring(0, length));
				// A code that is the beginning of the better one may stay above it: typing on leads to the other.
				if ((code + ":").compareTo(first + ":") < 0 && !first.startsWith(code)) demoted.add(code);
			}
		}
		List<String> out = new ArrayList<>(rank.size());
		for (String code : rank.keySet().stream().sorted().toList()) {
			out.add(":" + (demoted.contains(code) ? Character.toUpperCase(code.charAt(0)) + code.substring(1) : code) + ":");
		}
		return out;
	}

	/** Where the last word begins if it is an unfinished emoji code, or -1. */
	public static int wordStart(String input) {
		int start = Math.max(input.lastIndexOf(' '), input.lastIndexOf('"')) + 1;
		return start < input.length() && input.charAt(start) == ':' ? start : -1;
	}

	/** The completions for a word, ":smi": those that start with it, then those that contain it. */
	public static List<String> matching(Collection<String> completions, String word) {
		String typed = word.toLowerCase(Locale.ROOT);
		String inner = typed.substring(1);
		List<String> start = new ArrayList<>(), rest = new ArrayList<>();
		for (String completion : completions) {
			String code = completion.toLowerCase(Locale.ROOT);
			if (code.startsWith(typed)) start.add(completion);
			else if (inner.length() >= 2 && code.contains(inner)) rest.add(completion);
		}
		// Lower case first: that is how the ranking is written (see ranked).
		start.sort(Comparator.comparing((String c) -> !c.startsWith(typed)));
		start.addAll(rest);
		return start;
	}
}
