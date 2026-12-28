package dev.headmoji.fabric;

import com.mojang.serialization.JsonOps;
import dev.headmoji.core.Emoji;
import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Mark;
import dev.headmoji.core.Scanner;
import io.netty.buffer.ByteBuf;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.ObjectContents;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.chat.contents.objects.ObjectInfo;
import net.minecraft.network.codec.StreamCodec;
import org.jspecify.annotations.Nullable;

public final class Text {
	private record Key(Emoji emoji, boolean inChat) {
	}

	/** Emojis as the game's text, made once. */
	private static final Map<Key, Component> EMOJIS = new ConcurrentHashMap<>();
	private static final int MOST_KEPT = 5000;
	/** The codes of those emojis, for versions that cannot keep it in the text. */
	private static final Map<ObjectInfo, String> CODES = new ConcurrentHashMap<>();

	private Text() {
	}

	static void forget() {
		EMOJIS.clear();
		CODES.clear();
	}

	/** What to read instead of an emoji, null if it is none of ours. */
	public static @Nullable String code(ObjectInfo object) {
		return CODES.get(object);
	}

	static Component emoji(Emoji emoji, boolean inChat) {
		if (EMOJIS.size() > MOST_KEPT) forget();
		return EMOJIS.computeIfAbsent(new Key(emoji, inChat), key -> {
			var tree = GsonComponentSerializer.gson().serializeToTree(Headmoji.component(emoji, inChat)).getAsJsonObject();
			// What logs, chat bridges and others that read plain text get to see. The game knows this field since 26.1.
			tree.addProperty("fallback", emoji.typed());
			Component text = ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, tree).getOrThrow();
			if (text.getContents() instanceof ObjectContents object) CODES.put(object.contents(), emoji.typed());
			return text;
		});
	}

	static Component vanilla(net.kyori.adventure.text.Component text) {
		return ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, GsonComponentSerializer.gson().serializeToTree(text)).getOrThrow();
	}

	/** An emoji in chat that stays text until it is sent, see {@link Mark}. */
	static Component marked(Emoji emoji) {
		return Component.literal(emoji.typed()).withStyle(style -> style.withInsertion(Mark.of(emoji)));
	}

	/** Replaces emojis in every piece of text of a component. The same instance comes back if there are none. */
	static Component replace(Component component, Function<String, @Nullable List<Scanner.Piece>> scan, Function<Emoji, Component> draw) {
		MutableComponent out = null;
		Emoji marked = HeadmojiMod.headmoji() == null ? null : HeadmojiMod.headmoji().marked(component.getStyle().getInsertion());
		if (marked != null) {
			out = Component.empty().append(emoji(marked, true));
		} else if (component.getContents() instanceof PlainTextContents text) {
			List<Scanner.Piece> pieces = scan.apply(text.text());
			if (pieces != null) {
				out = Component.empty().setStyle(component.getStyle());
				for (Scanner.Piece piece : pieces) out.append(piece.emoji() == null ? Component.literal(piece.text()) : draw.apply(piece.emoji()));
			}
		} else if (component.getContents() instanceof TranslatableContents translatable) {
			Object[] arguments = translatable.getArgs().clone();
			boolean different = false;
			for (int i = 0; i < arguments.length; i++) {
				Component before = arguments[i] instanceof Component c ? c : arguments[i] instanceof String s ? Component.literal(s) : null;
				if (before == null) continue;
				Component now = replace(before, scan, draw);
				if (now == before) continue;
				arguments[i] = now;
				different = true;
			}
			if (different) out = MutableComponent.create(new TranslatableContents(translatable.getKey(), translatable.getFallback(), arguments)).setStyle(component.getStyle());
		}
		List<Component> siblings = component.getSiblings();
		if (out != null) {
			for (Component sibling : siblings) out.append(replace(sibling, scan, draw));
			return out;
		}
		for (int i = 0; i < siblings.size(); i++) {
			Component now = replace(siblings.get(i), scan, draw);
			if (out == null && now != siblings.get(i)) {
				out = component.plainCopy().setStyle(component.getStyle());
				for (int j = 0; j < i; j++) out.append(siblings.get(j));
			}
			if (out != null) out.append(now);
		}
		return out != null ? out : component;
	}

	/** A codec that draws the emojis of what it writes. */
	public static <B extends ByteBuf> StreamCodec<B, Component> drawing(StreamCodec<B, Component> codec) {
		return new StreamCodec<>() {
			@Override
			public Component decode(B in) {
				return codec.decode(in);
			}

			@Override
			public void encode(B out, Component text) {
				codec.encode(out, draw(text));
			}
		};
	}

	/** Draws tokens and marked codes. The same instance comes back if there are none. */
	static Component draw(Component text) {
		Headmoji headmoji = HeadmojiMod.headmoji();
		return headmoji != null && Mark.mayNeedDrawing(text.getString()) ? replace(text, headmoji::tokens, emoji -> emoji(emoji, false)) : text;
	}
}
