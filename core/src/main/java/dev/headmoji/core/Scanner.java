package dev.headmoji.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.Predicate;
import org.jspecify.annotations.Nullable;

/** Finds emojis in plain text. */
public final class Scanner {
	/** The form that works in any text the server sends: {@code <emoji:smile>}, {@code <emoji:@PlayerName>}. */
	public static final String TOKEN = "<emoji:";
	private static final int MAX_CODE = 40;
	/** Zero wide in Minecraft's own font. Put into a token it stays text, looking the same. */
	private static final String BREAK = "\u200c";

	/** Either text or an emoji. */
	public record Piece(@Nullable String text, @Nullable Emoji emoji) {
	}

	private Scanner() {
	}

	public static boolean hasToken(String text) {
		return text.contains(TOKEN);
	}

	/** Text of the server's own: every token becomes its emoji, unknown ones stay as they are. */
	public static @Nullable List<Piece> tokens(String text, Function<String, @Nullable Emoji> find) {
		return hasToken(text) ? scan(text, false, find) : null;
	}

	/**
	 * Text a player typed: {@code :code:} and tokens. Tokens that are refused are broken up, or the packet stage would draw them.
	 *
	 * @param find gets the code (or @player) and returns null for "leave it as text"
	 * @return null if nothing changes
	 */
	public static @Nullable List<Piece> typed(String text, Function<String, @Nullable Emoji> find) {
		return text.indexOf(':') < 0 ? null : scan(text, true, find);
	}

	/** Breaks up the tokens in a text that are not allowed. The same instance comes back if there are none. */
	public static String guard(String text, Predicate<String> allowed) {
		StringBuilder out = null;
		int done = 0;
		for (int at = text.indexOf(TOKEN); at >= 0; at = text.indexOf(TOKEN, at + 1)) {
			int start = at + TOKEN.length(), end = text.indexOf('>', start);
			if (end > start && end - start <= MAX_CODE && allowed.test(text.substring(start, end).toLowerCase(Locale.ROOT))) continue;
			if (out == null) out = new StringBuilder();
			out.append(text, done, at + 1).append(BREAK);
			done = at + 1;
		}
		return out == null ? text : out.append(text, done, text.length()).toString();
	}

	private static @Nullable List<Piece> scan(String s, boolean typed, Function<String, @Nullable Emoji> find) {
		List<Piece> out = new ArrayList<>();
		StringBuilder text = new StringBuilder();
		boolean changed = false;
		int i = 0;
		while (i < s.length()) {
			char c = s.charAt(i);
			boolean token = c == '<' && s.startsWith(TOKEN, i);
			if (token || typed && c == ':') {
				int start = i + (token ? TOKEN.length() : 1);
				int end = s.indexOf(token ? '>' : ':', start);
				if (end > start && end - start <= MAX_CODE) {
					Emoji emoji = find.apply(s.substring(start, end).toLowerCase(Locale.ROOT));
					if (emoji != null) {
						if (!text.isEmpty()) out.add(new Piece(text.toString(), null));
						text.setLength(0);
						out.add(new Piece(null, emoji));
						changed = true;
						i = end + 1;
						continue;
					}
				}
				if (token && typed) {
					text.append('<').append(BREAK);
					changed = true;
					i++;
					continue;
				}
			}
			text.append(c);
			i++;
		}
		if (!changed) return null;
		if (!text.isEmpty()) out.add(new Piece(text.toString(), null));
		return out;
	}
}
