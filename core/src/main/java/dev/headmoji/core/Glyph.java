package dev.headmoji.core;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.key.InvalidKeyException;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.object.PlayerHeadObjectContents;
import org.jspecify.annotations.Nullable;

/** What is drawn in place of an emoji code: the face of a skin, or a sprite every client already has. */
public sealed interface Glyph {
	ObjectContents contents();

	/** The face of a skin on Mojang's texture server. */
	record Head(String hash, boolean hat) implements Glyph {
		/** The value of the "textures" profile property, as player heads carry it. */
		public String textures() {
			String json = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/" + hash + "\"}}}";
			return Base64.getEncoder().encodeToString(json.getBytes(StandardCharsets.UTF_8));
		}

		@Override
		public ObjectContents contents() {
			return ObjectContents.playerHead().profileProperty(PlayerHeadObjectContents.property("textures", textures())).hat(hat).build();
		}
	}

	/** A sprite of a vanilla atlas: items, blocks, the HUD... */
	record Sprite(Key atlas, Key sprite) implements Glyph {
		@Override
		public ObjectContents contents() {
			return ObjectContents.sprite(atlas, sprite);
		}
	}

	/** The head of a player. Without textures the client looks the name up itself. */
	record Player(String name, @Nullable UUID id, @Nullable String textures) implements Glyph {
		@Override
		public ObjectContents contents() {
			var head = ObjectContents.playerHead().name(name).hat(true);
			if (id != null) head.id(id);
			if (textures != null) head.profileProperty(PlayerHeadObjectContents.property("textures", textures));
			return head.build();
		}
	}

	Pattern URL = Pattern.compile("(?:https?://)?textures\\.minecraft\\.net/texture/([0-9a-fA-F]{32,64})");
	Pattern HASH = Pattern.compile("[0-9a-fA-F]{32,64}");

	/**
	 * Reads a texture as written in a pack file or a command:
	 * a texture hash, a textures.minecraft.net URL, the Base64 "Value" head sites show,
	 * or a vanilla sprite ("item/diamond", "block/stone", "gui/hud/heart/full", "atlas:some/sprite").
	 *
	 * @return null if it is none of these
	 */
	static @Nullable Glyph parse(@Nullable String text, boolean hat) {
		if (text == null) return null;
		String s = text.strip();
		if (HASH.matcher(s).matches()) return new Head(s.toLowerCase(java.util.Locale.ROOT), hat);
		Matcher url = URL.matcher(s);
		if (url.matches()) return new Head(url.group(1).toLowerCase(java.util.Locale.ROOT), hat);
		try {
			if (s.startsWith("item/")) return new Sprite(Key.key("items"), Key.key(s));
			if (s.startsWith("block/")) return new Sprite(Key.key("blocks"), Key.key(s));
			if (s.startsWith("gui/")) return new Sprite(Key.key("gui"), Key.key(s.substring(4)));
			int colon = s.indexOf(':');
			if (colon > 0 && !s.contains("//")) return new Sprite(Key.key(s.substring(0, colon)), Key.key(s.substring(colon + 1)));
		} catch (InvalidKeyException e) {
			return null;
		}
		return fromBase64(s, hat);
	}

	private static @Nullable Glyph fromBase64(String s, boolean hat) {
		try {
			JsonObject json = JsonParser.parseString(new String(Base64.getDecoder().decode(s), StandardCharsets.UTF_8)).getAsJsonObject();
			String link = json.getAsJsonObject("textures").getAsJsonObject("SKIN").get("url").getAsString();
			Matcher url = URL.matcher(link);
			return url.matches() ? new Head(url.group(1).toLowerCase(java.util.Locale.ROOT), hat) : null;
		} catch (RuntimeException e) {
			return null;
		}
	}

	/** The form {@link #parse} reads back, for pack files. */
	default String text() {
		return switch (this) {
			case Head h -> h.hash();
			case Sprite s when s.atlas().value().equals("items") && s.sprite().asString().startsWith("minecraft:item/") -> s.sprite().value();
			case Sprite s when s.atlas().value().equals("blocks") && s.sprite().asString().startsWith("minecraft:block/") -> s.sprite().value();
			case Sprite s when s.atlas().value().equals("gui") && s.sprite().namespace().equals("minecraft") -> "gui/" + s.sprite().value();
			case Sprite s -> s.atlas().value() + ":" + s.sprite().value();
			case Player p -> throw new IllegalStateException("player heads are not stored");
		};
	}
}
