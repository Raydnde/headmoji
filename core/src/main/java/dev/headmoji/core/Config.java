package dev.headmoji.core;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jspecify.annotations.Nullable;

/** config.yml. Whatever is missing in the file comes from the one in the jar. */
public final class Config {
	private final Map<?, ?> file, defaults;
	public final boolean chat, playerHeads, completion, sounds;
	public final Set<String> commands = new HashSet<>();
	public final int perMessage, rateEmojis, rateSeconds;
	public final String index;

	private Config(Map<?, ?> file, Map<?, ?> defaults) {
		this.file = file;
		this.defaults = defaults;
		chat = bool("chat.emojis");
		playerHeads = bool("chat.player-heads");
		completion = bool("chat.tab-completion");
		sounds = bool("menu-sounds");
		if (get("chat.commands") instanceof List<?> list) for (Object c : list) commands.add(String.valueOf(c).toLowerCase(Locale.ROOT));
		perMessage = number("limits.per-message");
		rateEmojis = number("limits.rate.emojis");
		rateSeconds = Math.max(1, number("limits.rate.seconds"));
		index = text("browser.index").strip();
	}

	static Config load(Path path, Consumer<String> warn) throws IOException {
		String builtIn;
		try (InputStream in = Config.class.getResourceAsStream("/headmoji-config.yml")) {
			builtIn = new String(in.readAllBytes(), StandardCharsets.UTF_8);
		}
		Map<?, ?> defaults = (Map<?, ?>) Yamls.load(builtIn);
		if (!Files.exists(path)) Pack.write(path, builtIn);
		Map<?, ?> file = Map.of();
		try {
			if (Yamls.load(Files.readString(path)) instanceof Map<?, ?> map) file = map;
		} catch (RuntimeException e) {
			warn.accept("config.yml is not valid YAML, using the defaults: " + e.getMessage());
		}
		return new Config(file, defaults);
	}

	private @Nullable Object get(String path) {
		Object value = get(file, path);
		return value != null ? value : get(defaults, path);
	}

	private static @Nullable Object get(Map<?, ?> map, String path) {
		Object value = map;
		for (String key : path.split("\\.")) value = value instanceof Map<?, ?> m ? m.get(key) : null;
		return value;
	}

	private boolean bool(String path) {
		return "true".equalsIgnoreCase(text(path));
	}

	private int number(String path) {
		try {
			return Math.max(0, Integer.parseInt(text(path)));
		} catch (NumberFormatException e) {
			return Integer.parseInt(String.valueOf(get(defaults, path)));
		}
	}

	private String text(String path) {
		return String.valueOf(get(path));
	}

	/** A message of the config. Arguments come in pairs: the tag's name and its text or component. */
	public Component message(String key, Object... arguments) {
		TagResolver.Builder tags = TagResolver.builder();
		for (int i = 0; i < arguments.length; i += 2) {
			String name = (String) arguments[i];
			tags.resolver(arguments[i + 1] instanceof Component c ? Placeholder.component(name, c) : Placeholder.unparsed(name, String.valueOf(arguments[i + 1])));
		}
		return MiniMessage.miniMessage().deserialize(text("messages." + key), tags.build());
	}
}
