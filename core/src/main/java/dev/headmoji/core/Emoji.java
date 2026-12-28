package dev.headmoji.core;

/** One emoji. The code is what stands between the colons, always lower case; pack is empty for player heads. */
public record Emoji(String code, String pack, Glyph glyph) {
	public static final java.util.regex.Pattern CODE = java.util.regex.Pattern.compile("[a-z0-9_+-]{1,32}");

	public String typed() {
		return ":" + code + ":";
	}
}
