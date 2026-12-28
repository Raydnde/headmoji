package dev.headmoji.core;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * A category of emojis, one file in packs/.
 *
 * @param icon       item id shown in menus, or a texture as {@link Glyph#parse} reads it; null: the first emoji
 * @param restricted only players with headmoji.pack.&lt;id&gt; may use it
 * @param hidden     only admins see and use it; the server can still place its emojis anywhere
 * @param order      packs with a lower number come first in menus
 * @param version    set by packs from the browser, 0 otherwise
 */
public record Pack(String id, String name, String description, @Nullable String icon, boolean restricted, boolean hidden, int version, int order,
		Map<String, Emoji> emojis) {
	public static final Pattern ID = Pattern.compile("[a-z0-9_-]{1,32}");
	private static final int LAST = 100;
	private static final int MAX_BYTES = 1 << 20;

	public String permission() {
		return "headmoji.pack." + id;
	}

	/** A file name for a pack called this, or null if nothing usable is left. */
	public static @Nullable String idOf(String name) {
		String id = name.strip().toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
		return ID.matcher(id).matches() ? id : null;
	}

	public static Pack empty(String id, String name) {
		return new Pack(id, name, "", null, false, false, 0, LAST, Map.of());
	}

	public Pack withIcon(@Nullable String icon) {
		return new Pack(id, name, description, icon, restricted, hidden, version, order, emojis);
	}

	public Pack withName(String name) {
		return new Pack(id, name, description, icon, restricted, hidden, version, order, emojis);
	}

	public Pack withAccess(boolean restricted, boolean hidden) {
		return new Pack(id, name, description, icon, restricted, hidden, version, order, emojis);
	}

	public Pack with(Emoji emoji) {
		Map<String, Emoji> all = new LinkedHashMap<>(emojis);
		all.put(emoji.code(), emoji);
		return new Pack(id, name, description, icon, restricted, hidden, version, order, all);
	}

	public Pack without(String code) {
		Map<String, Emoji> all = new LinkedHashMap<>(emojis);
		all.remove(code);
		return new Pack(id, name, description, icon, restricted, hidden, version, order, all);
	}

	/**
	 * Reads a pack file. Emojis that make no sense are left out and reported in {@code problems}.
	 *
	 * @throws IOException if it is not a pack at all
	 */
	public static Pack read(String id, String yaml, List<String> problems) throws IOException {
		if (yaml.length() > MAX_BYTES) throw new IOException("larger than 1 MB");
		Object root;
		try {
			root = Yamls.load(yaml);
		} catch (RuntimeException e) {
			throw new IOException("not valid YAML: " + e.getMessage(), e);
		}
		if (!(root instanceof Map<?, ?> map)) throw new IOException("empty or not a pack");
		Map<String, Emoji> emojis = new LinkedHashMap<>();
		if (map.get("emojis") instanceof Map<?, ?> entries) {
			for (var entry : entries.entrySet()) {
				String code = String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT);
				Object value = entry.getValue();
				boolean hat = true;
				if (value instanceof Map<?, ?> details) {
					hat = flag(details, "hat", true, problems);
					value = details.get("texture");
				}
				Glyph glyph = value == null ? null : Glyph.parse(value.toString(), hat);
				if (!Emoji.CODE.matcher(code).matches()) problems.add("'" + code + "': codes are 1-32 of a-z 0-9 _ + -");
				else if (glyph == null) problems.add("'" + code + "': not a texture: " + value);
				else emojis.put(code, new Emoji(code, id, glyph));
			}
		}
		return new Pack(id, string(map, "name", id), string(map, "description", ""), map.get("icon") == null ? null : map.get("icon").toString(),
				flag(map, "restricted", false, problems), flag(map, "hidden", false, problems), number(map.get("version"), 0), number(map.get("order"), LAST), emojis);
	}

	private static String string(Map<?, ?> map, String key, String fallback) {
		Object value = map.get(key);
		return value == null ? fallback : value.toString();
	}

	/** Anything unclear counts as true and is reported: better a locked pack than one open to everybody by mistake. */
	private static boolean flag(Map<?, ?> map, String key, boolean fallback, List<String> problems) {
		Object value = map.get(key);
		if (value == null) return fallback;
		switch (value.toString().strip().toLowerCase(Locale.ROOT)) {
			case "true", "yes", "on" -> {
				return true;
			}
			case "false", "no", "off" -> {
				return false;
			}
			default -> {
				problems.add(key + ": '" + value + "' is neither true nor false, using true");
				return true;
			}
		}
	}

	private static int number(@Nullable Object value, int fallback) {
		try {
			return value == null ? fallback : Integer.parseInt(value.toString());
		} catch (NumberFormatException e) {
			return fallback;
		}
	}

	public String toYaml() {
		Map<String, Object> map = new LinkedHashMap<>();
		map.put("name", name);
		if (!description.isEmpty()) map.put("description", description);
		if (icon != null) map.put("icon", icon);
		if (version != 0) map.put("version", version);
		if (order != LAST) map.put("order", order);
		map.put("restricted", restricted);
		map.put("hidden", hidden);
		Map<String, Object> entries = new LinkedHashMap<>();
		for (Emoji emoji : emojis.values()) {
			String texture = emoji.glyph().text();
			if (emoji.glyph() instanceof Glyph.Head head && !head.hat()) {
				Map<String, Object> details = new LinkedHashMap<>();
				details.put("texture", texture);
				details.put("hat", false);
				entries.put(emoji.code(), details);
			} else {
				entries.put(emoji.code(), texture);
			}
		}
		map.put("emojis", entries);
		return Yamls.dump(map);
	}

	public void save(Path dir) throws IOException {
		write(dir.resolve(id + ".yml"), toYaml());
	}

	/** Writes a file so that a crash never leaves half of it. */
	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Path temp = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(temp, text, StandardCharsets.UTF_8);
		Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
	}

	/** The order in menus. */
	static final java.util.Comparator<Pack> ORDER = java.util.Comparator.comparingInt(Pack::order).thenComparing(Pack::id);

	/** All packs of a folder, in order. */
	public static List<Pack> readAll(Path dir, java.util.function.Consumer<String> warn) throws IOException {
		List<Pack> packs = new ArrayList<>();
		if (!Files.isDirectory(dir)) return packs;
		List<Path> files;
		try (var list = Files.list(dir)) {
			files = list.filter(f -> f.getFileName().toString().endsWith(".yml")).sorted().toList();
		}
		for (Path file : files) {
			String name = file.getFileName().toString();
			String id = name.substring(0, name.length() - 4);
			if (!ID.matcher(id).matches()) {
				warn.accept("packs/" + name + " skipped: file names are 1-32 of a-z 0-9 _ -");
				continue;
			}
			List<String> problems = new ArrayList<>();
			try {
				packs.add(read(id, Files.readString(file), problems));
			} catch (IOException e) {
				warn.accept("packs/" + name + " skipped: " + e.getMessage());
			}
			for (String problem : problems) warn.accept("packs/" + name + ", " + problem);
		}
		packs.sort(ORDER);
		return packs;
	}
}
