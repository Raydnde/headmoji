package dev.headmoji.paper;

import dev.headmoji.core.Emoji;
import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Mark;
import dev.headmoji.core.Scanner;
import dev.headmoji.core.User;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.TranslationArgument;
import org.jspecify.annotations.Nullable;

final class Text {
	private Text() {
	}

	/** An emoji in chat that is still text for logs, chat bridges and every other plugin. See {@link Mark}. */
	static Component marked(Emoji emoji) {
		return Component.text(emoji.typed()).insertion(Mark.of(emoji));
	}

	/** Draws tokens and marked codes. The same instance comes back if there are none. */
	static Component draw(Component component, Headmoji headmoji) {
		return replace(component, headmoji::tokens, emoji -> Headmoji.component(emoji, false), insertion -> {
			Emoji emoji = headmoji.marked(insertion);
			return emoji == null ? null : Headmoji.component(emoji, true);
		});
	}

	/** Breaks up the tokens this player may not use. The same instance comes back if there are none. */
	static Component guard(Component component, Headmoji headmoji, User user) {
		return replace(component, text -> {
			String now = headmoji.guard(user, text);
			return now.equals(text) ? null : List.of(new Scanner.Piece(now, null));
		}, emoji -> Component.empty());
	}

	/** Replaces emojis in every piece of text of a component. The same instance comes back if there are none. */
	static Component replace(Component component, Function<String, @Nullable List<Scanner.Piece>> scan, Function<Emoji, Component> draw) {
		return replace(component, scan, draw, insertion -> null);
	}

	private static Component replace(Component component, Function<String, @Nullable List<Scanner.Piece>> scan, Function<Emoji, Component> draw,
			Function<String, @Nullable Component> drawMarked) {
		List<Component> children = new ArrayList<>(component.children().size());
		boolean changed = false;
		for (Component child : component.children()) {
			Component now = replace(child, scan, draw, drawMarked);
			changed |= now != child;
			children.add(now);
		}
		if (component instanceof TextComponent text) {
			Component marked = text.insertion() == null ? null : drawMarked.apply(text.insertion());
			if (marked != null) return marked.children(children);
			List<Scanner.Piece> pieces = scan.apply(text.content());
			if (pieces != null) {
				List<Component> all = new ArrayList<>(pieces.size() + children.size());
				for (Scanner.Piece piece : pieces) all.add(piece.emoji() == null ? Component.text(piece.text()) : draw.apply(piece.emoji()));
				all.addAll(children);
				return text.content("").children(all);
			}
		} else if (component instanceof TranslatableComponent translatable) {
			List<Component> arguments = new ArrayList<>(translatable.arguments().size());
			boolean different = false;
			for (TranslationArgument argument : translatable.arguments()) {
				Component before = argument.asComponent(), now = replace(before, scan, draw, drawMarked);
				different |= now != before;
				arguments.add(now);
			}
			if (different) component = translatable.arguments(arguments);
		}
		return changed ? component.children(children) : component;
	}
}
