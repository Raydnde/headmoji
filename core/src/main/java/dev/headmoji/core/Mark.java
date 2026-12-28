package dev.headmoji.core;

import java.util.UUID;
import java.util.regex.Pattern;

/**
 * In chat an emoji stays the text :code: for logs, chat bridges and everything else on the server, and only becomes a picture on its way
 * to the players. Its insertion says that it may: random, so that nobody can write it.
 */
public final class Mark {
	private static final String START = "headmoji:" + UUID.randomUUID() + ":";
	private static final Pattern CODE = Pattern.compile(":[a-zA-Z0-9_+-]{1,32}:");

	private Mark() {
	}

	public static String of(Emoji emoji) {
		return START + (emoji.pack().isEmpty() ? "@" : "") + emoji.code();
	}

	/** Quickly tells most text that has nothing to draw. */
	public static boolean mayNeedDrawing(String text) {
		return Scanner.hasToken(text) || text.indexOf(':') >= 0 && CODE.matcher(text).find();
	}

	static boolean is(String insertion) {
		return insertion.startsWith(START);
	}

	static String token(String insertion) {
		return Scanner.TOKEN + insertion.substring(START.length()) + ">";
	}
}
