package dev.headmoji.core;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class LimitsTest {
	@Test
	void theWindowMovesAlong() {
		Limits limits = new Limits();
		UUID player = new UUID(0, 1);
		assertTrue(limits.take(player, 2, 1000, 0));
		assertTrue(limits.take(player, 2, 1000, 600));
		assertFalse(limits.take(player, 2, 1000, 900));
		assertTrue(limits.take(player, 2, 1000, 1000));
		assertFalse(limits.take(player, 2, 1000, 1500));
		assertTrue(limits.take(new UUID(0, 2), 2, 1000, 1500));
	}
}
