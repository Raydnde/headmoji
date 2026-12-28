package dev.headmoji.paper;

import dev.headmoji.core.Scanner;
import java.util.Locale;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.jspecify.annotations.Nullable;

/** %headmoji_smile% gives {@code <emoji:smile>}, which is drawn wherever the text ends up. */
final class Placeholders extends PlaceholderExpansion {
	private final HeadmojiPlugin plugin;

	Placeholders(HeadmojiPlugin plugin) {
		this.plugin = plugin;
	}

	@Override
	public String getIdentifier() {
		return "headmoji";
	}

	@Override
	public String getAuthor() {
		return "Headmoji";
	}

	@Override
	public String getVersion() {
		return plugin.version();
	}

	@Override
	public boolean persist() {
		return true;
	}

	@Override
	public @Nullable String onRequest(@Nullable OfflinePlayer viewer, String text) {
		if (text.startsWith("player:")) {
			String name = text.equals("player:me") ? viewer == null ? null : viewer.getName() : text.substring(7);
			return name == null ? "" : Scanner.TOKEN + "@" + name + ">";
		}
		String code = text.toLowerCase(Locale.ROOT);
		return plugin.headmoji().find(code) == null ? null : Scanner.TOKEN + code + ">";
	}
}
