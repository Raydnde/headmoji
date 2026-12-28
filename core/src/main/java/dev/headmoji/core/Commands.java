package dev.headmoji.core;

import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.jspecify.annotations.Nullable;

/**
 * /emoji and /headmoji, for whatever command source {@code S} the platform has.
 *
 * @param headmoji null until the server has started
 */
public record Commands<S>(Supplier<@Nullable Headmoji> headmoji, Brigadier<S> kit) {
	public List<LiteralArgumentBuilder<S>> all() {
		return List.of(emoji(), admin());
	}

	private LiteralArgumentBuilder<S> emoji() {
		return literal("emoji")
				.requires(kit.requires(s -> !(s instanceof User user) || user.has("headmoji.use", true)))
				.executes(c -> user(c, user -> headmoji.get().menus.picker(user, 0)))
				.then(literal("fav").executes(c -> user(c, user -> headmoji.get().menus.favorites(user, 0))))
				.then(literal("search").then(argument("text", kit.text())
						.executes(c -> user(c, user -> headmoji.get().menus.search(user, StringArgumentType.getString(c, "text"), 0)))));
	}

	private LiteralArgumentBuilder<S> admin() {
		SuggestionProvider<S> packs = kit.suggests((c, builder) -> {
			Headmoji h = headmoji.get();
			if (h != null) for (Pack pack : h.packs()) if (pack.id().startsWith(builder.getRemainingLowerCase())) builder.suggest(pack.id());
		});
		SuggestionProvider<S> codes = kit.suggests((c, builder) -> {
			Pack pack = headmoji.get() == null ? null : headmoji.get().pack(StringArgumentType.getString(c, "pack"));
			if (pack != null) for (String code : pack.emojis().keySet()) if (code.startsWith(builder.getRemainingLowerCase())) builder.suggest(code);
		});
		return literal("headmoji")
				.requires(kit.requires(Sender::isAdmin))
				.executes(c -> user(c, user -> headmoji.get().menus.admin(user, 0)))
				.then(literal("browse").executes(c -> user(c, user -> headmoji.get().menus.browse(user))))
				.then(literal("reload").executes(c -> run(c, to -> {
					Headmoji h = headmoji.get();
					if (h.attempt(to, h::reload)) to.send(h.config().message("reloaded", "packs", h.packs().size(), "emojis", h.count()));
				})))
				.then(literal("list").executes(c -> run(c, to -> {
					for (Pack pack : headmoji.get().packs()) {
						Component line = Component.text(pack.id() + " (" + pack.emojis().size() + "):", NamedTextColor.YELLOW);
						for (Emoji emoji : pack.emojis().values()) line = line.append(Component.space()).append(to instanceof User ? Headmoji.component(emoji, true) : Component.text(emoji.typed()));
						to.send(line);
					}
				})))
				.then(literal("create").then(argument("name", kit.text())
						.executes(c -> run(c, to -> headmoji.get().menus.create(to, StringArgumentType.getString(c, "name"))))))
				.then(literal("delete").then(argument("pack", kit.word()).suggests(packs).executes(c -> run(c, to -> {
					Headmoji h = headmoji.get();
					String id = StringArgumentType.getString(c, "pack");
					h.attempt(to, () -> to.send(h.config().message(h.delete(id) ? "pack-deleted" : "pack-unknown", "pack", id)));
				}))))
				.then(literal("add").then(argument("pack", kit.word()).suggests(packs)
						.then(argument("code", kit.word()).then(argument("texture", kit.text())
								.executes(c -> run(c, to -> headmoji.get().menus.add(to, StringArgumentType.getString(c, "pack"), StringArgumentType.getString(c, "code"),
										StringArgumentType.getString(c, "texture"), true)))))))
				.then(literal("hat").then(argument("pack", kit.word()).suggests(packs)
						.then(argument("code", kit.word()).suggests(codes).then(argument("shown", kit.bool())
								.executes(c -> run(c, to -> change(to, c, BoolArgumentType.getBool(c, "shown"))))))))
				.then(literal("remove").then(argument("pack", kit.word()).suggests(packs)
						.then(argument("code", kit.word()).suggests(codes).executes(c -> run(c, to -> change(to, c, null))))));
	}

	/** Removes an emoji, or shows and hides its overlay layer. */
	private void change(Sender to, CommandContext<S> c, @Nullable Boolean hat) {
		Headmoji h = headmoji.get();
		String id = StringArgumentType.getString(c, "pack"), code = StringArgumentType.getString(c, "code").toLowerCase(java.util.Locale.ROOT);
		Pack pack = h.pack(id);
		Emoji emoji = pack == null ? null : pack.emojis().get(code);
		if (pack == null) to.send(h.config().message("pack-unknown", "pack", id));
		else if (emoji == null) to.send(h.config().message("emoji-unknown", "code", ":" + code + ":"));
		else if (hat == null) {
			if (h.attempt(to, () -> h.edit(id, p -> p.without(code)))) to.send(h.config().message("emoji-removed", "code", emoji.typed(), "pack", pack.name()));
		} else if (emoji.glyph() instanceof Glyph.Head head) {
			Emoji changed = new Emoji(code, id, new Glyph.Head(head.hash(), hat));
			if (h.attempt(to, () -> h.edit(id, p -> p.with(changed)))) to.send(Headmoji.component(changed, false));
		} else to.send(h.config().message("emoji-no-overlay", "code", emoji.typed()));
	}

	private int user(CommandContext<S> context, Consumer<User> action) {
		return run(context, to -> {
			if (to instanceof User user) action.accept(user);
			else to.send(headmoji.get().config().message("players-only"));
		});
	}

	private int run(CommandContext<S> context, Consumer<Sender> action) {
		if (headmoji.get() == null) return 0;
		action.accept(kit.sender(context.getSource()));
		return 1;
	}

	private LiteralArgumentBuilder<S> literal(String name) {
		return LiteralArgumentBuilder.literal(name);
	}

	private <T> RequiredArgumentBuilder<S, T> argument(String name, com.mojang.brigadier.arguments.ArgumentType<T> type) {
		return RequiredArgumentBuilder.argument(name, type);
	}
}
