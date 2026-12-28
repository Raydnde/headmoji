package dev.headmoji.core;

import java.util.ArrayDeque;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** How many emojis each player sent lately. */
final class Limits {
	private final Map<UUID, ArrayDeque<Long>> sent = new ConcurrentHashMap<>();

	/** Counts one emoji, unless the player already sent {@code max} within the window. */
	boolean take(UUID player, int max, long windowMillis, long now) {
		ArrayDeque<Long> times = sent.computeIfAbsent(player, id -> new ArrayDeque<>());
		synchronized (times) {
			while (!times.isEmpty() && now - times.peekFirst() >= windowMillis) times.removeFirst();
			if (times.size() >= max) return false;
			times.addLast(now);
			return true;
		}
	}

	void forget(UUID player) {
		sent.remove(player);
	}
}
