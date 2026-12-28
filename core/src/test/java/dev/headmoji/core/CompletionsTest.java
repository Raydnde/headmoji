package dev.headmoji.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CompletionsTest {
	/** The order of the client: sorted ignoring case, those that start with the typed text in the same case first. */
	private static List<String> client(List<String> completions, String word) {
		List<String> matching = completions.stream().filter(c -> c.toLowerCase(Locale.ROOT).startsWith(word)).sorted(String.CASE_INSENSITIVE_ORDER).toList();
		List<String> out = new ArrayList<>(matching.stream().filter(c -> c.startsWith(word)).toList());
		matching.stream().filter(c -> !c.startsWith(word)).forEach(out::add);
		return out;
	}

	@Test
	void theMostImportantComesFirst() {
		List<String> ranked = Completions.ranked(List.of("heart", "smile", "headache", "sad", "small", "health"));
		assertEquals(":heart:", client(ranked, ":he").getFirst());
		assertEquals(":heart:", client(ranked, ":hea").getFirst());
		assertEquals(":smile:", client(ranked, ":sm").getFirst());
		assertTrue(ranked.contains(":Headache:") && ranked.contains(":sad:"));
		assertEquals(6, ranked.size());
		assertEquals(List.of(":fire:", ":fire_resistance:"), Completions.ranked(List.of("fire_resistance", "fire")));
	}

	@Test
	void insideCommands() {
		assertEquals(9, Completions.wordStart("/msg Bob :smi"));
		assertEquals(-1, Completions.wordStart("/msg Bob smi"));
		assertEquals(-1, Completions.wordStart("/msg "));
		assertEquals(List.of(":smile:", ":Small:", ":big_smile:"), Completions.matching(List.of(":Small:", ":big_smile:", ":smile:"), ":sm"));
	}
}
