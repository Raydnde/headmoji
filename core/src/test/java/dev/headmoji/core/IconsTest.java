package dev.headmoji.core;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;

class IconsTest {
	/** Menus show items, so a sprite that is none needs one that stands for it. */
	@Test
	void everySpriteOfThePacksHasAnItem() throws Exception {
		Properties icons = new Properties();
		try (var in = IconsTest.class.getResourceAsStream("/icons.properties")) {
			icons.load(in);
		}
		Browser browser = new Browser("test");
		List<String> missing = new ArrayList<>();
		for (Browser.Entry entry : browser.bundled()) {
			for (Emoji emoji : browser.fetch(entry, new ArrayList<>()).emojis().values()) {
				if (!(emoji.glyph() instanceof Glyph.Sprite sprite)) continue;
				String name = sprite.sprite().value();
				if (!name.startsWith("item/") && !icons.containsKey(name.replaceFirst("^block/", ""))) missing.add(emoji.code());
			}
		}
		assertEquals(List.of(), missing);
	}
}
