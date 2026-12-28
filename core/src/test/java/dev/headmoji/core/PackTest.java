package dev.headmoji.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class PackTest {
	@Test
	void flagsAreReadInAnyCase() throws IOException {
		for (String yes : List.of("true", "True", "TRUE", "yes", "'on'")) {
			List<String> problems = new ArrayList<>();
			Pack pack = Pack.read("a", "restricted: " + yes + "\nhidden: " + yes, problems);
			assertTrue(pack.restricted() && pack.hidden() && problems.isEmpty(), yes);
		}
		assertFalse(Pack.read("a", "restricted: False\nhidden: no", new ArrayList<>()).restricted());
		List<String> problems = new ArrayList<>();
		assertTrue(Pack.read("a", "restricted: ture", problems).restricted());
		assertEquals(1, problems.size());
	}

	private static final String HASH = "a0d507913df281957e7b037cf1050f3432d25a57a3d7df1a64e5d64ffdcf802e";

	@Test
	void everyWayToWriteATexture() {
		Glyph.Head head = new Glyph.Head(HASH, true);
		assertEquals(head, Glyph.parse(HASH, true));
		assertEquals(head, Glyph.parse("https://textures.minecraft.net/texture/" + HASH, true));
		assertEquals(head, Glyph.parse(head.textures(), true));
		assertInstanceOf(Glyph.Sprite.class, Glyph.parse("item/diamond", true));
		assertNull(Glyph.parse("https://example.com/texture/" + HASH, true));
		assertNull(Glyph.parse("hello", true));
		assertNull(Glyph.parse("item/Not Valid", true));
		for (String text : List.of("item/diamond", "block/stone", "gui/hud/heart/full", "particles:glow", HASH)) assertEquals(text, Glyph.parse(text, true).text());
	}

	@Test
	void namesYamlWouldTurnIntoSomethingElse() throws IOException {
		List<String> problems = new ArrayList<>();
		Pack pack = Pack.read("test", "name: Test\nrestricted: true\nemojis:\n  yes: item/lime_dye\n  no: item/red_dye\n  100: item/paper\n  Bad Code: item/paper\n  broken: nothing\n", problems);
		assertEquals(List.of("yes", "no", "100"), List.copyOf(pack.emojis().keySet()));
		assertTrue(pack.restricted());
		assertEquals(2, problems.size());
	}

	@Test
	void surviveBeingSaved() throws IOException {
		Pack pack = Pack.empty("test", "No").withAccess(true, false).withIcon("diamond").with(new Emoji("yes", "test", new Glyph.Head(HASH, false))).with(new Emoji("on", "test", Glyph.parse("gui/hud/heart/full", true)));
		assertEquals(pack, Pack.read("test", pack.toYaml(), new ArrayList<>()));
		assertThrows(IOException.class, () -> Pack.read("test", "just text", new ArrayList<>()));
		assertThrows(IOException.class, () -> Pack.read("test", "a: [", new ArrayList<>()));
	}

	@Test
	void ids() {
		assertEquals("my_faces", Pack.idOf(" My Faces! "));
		assertNull(Pack.idOf("../.."));
		assertNull(Pack.idOf("ä"));
	}

	@Test
	void bundledPacksAreComplete() throws IOException {
		Browser browser = new Browser("test");
		List<Browser.Entry> entries = browser.bundled();
		assertTrue(entries.size() >= 3);
		for (Browser.Entry entry : entries) {
			List<String> problems = new ArrayList<>();
			Pack pack = browser.fetch(entry, problems);
			assertEquals(List.of(), problems, entry.id());
			assertEquals(entry.emojis(), pack.emojis().size(), entry.id());
			assertEquals(entry.version(), pack.version(), entry.id());
			assertNotNull(entry.icon());
		}
	}
}
