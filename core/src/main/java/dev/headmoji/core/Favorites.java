package dev.headmoji.core;

import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The favourite emojis of every player, in favorites.json. */
final class Favorites {
	private final Path file;
	private final Map<UUID, Set<String>> all = new ConcurrentHashMap<>();
	private boolean changed;

	Favorites(Path file) {
		this.file = file;
	}

	void load() throws IOException {
		if (!Files.exists(file)) return;
		try {
			Map<UUID, LinkedHashSet<String>> read = new Gson().fromJson(Files.readString(file), new TypeToken<Map<UUID, LinkedHashSet<String>>>() {
			}.getType());
			if (read != null) all.putAll(read);
		} catch (RuntimeException e) {
			throw new IOException("favorites.json is broken: " + e.getMessage(), e);
		}
	}

	synchronized List<String> of(UUID player) {
		return List.copyOf(all.getOrDefault(player, Set.of()));
	}

	/** @return whether it is a favourite now */
	synchronized boolean toggle(UUID player, String code) {
		changed = true;
		Set<String> codes = all.computeIfAbsent(player, id -> new LinkedHashSet<>());
		if (codes.add(code)) return true;
		codes.remove(code);
		if (codes.isEmpty()) all.remove(player);
		return false;
	}

	synchronized void save() throws IOException {
		if (!changed) return;
		Pack.write(file, new Gson().toJson(all));
		changed = false;
	}
}
