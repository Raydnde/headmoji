package dev.headmoji.core;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.function.IntConsumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.jspecify.annotations.Nullable;

/** The chest menus. Rows one to five are content, the last row is buttons. */
final class Menus {
	private static final int PREVIOUS = 45, LEFT = 47, MIDDLE = 49, RIGHT = 51, NEXT = 53;
	private static final int LONGEST_NAME = 32;
	private static final Properties ICONS = icons();

	private final Headmoji headmoji;

	Menus(Headmoji headmoji) {
		this.headmoji = headmoji;
	}

	private record Entry(Menu.Icon icon, Menu.@Nullable Handler handler) {
	}

	private Component text(String key, Object... arguments) {
		return plain(headmoji.config().message(key, arguments));
	}

	/** Item names are slanted unless they say otherwise. */
	private static Component plain(Component text) {
		return text.decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
	}

	private Menu.Icon button(String item, String key, Object... arguments) {
		return new Menu.Icon(item, null, text(key, arguments), List.of(), false);
	}

	private void open(User user, Menu menu) {
		headmoji.forgetQuestion(user);
		if (headmoji.config().sounds) user.sound(User.Sound.CLICK);
		user.open(menu);
	}

	private void done(User user, boolean ok) {
		if (headmoji.config().sounds) user.sound(ok ? User.Sound.DONE : User.Sound.NO);
	}

	/** Fills the content rows with one page and adds the arrows. */
	private void page(User user, Menu menu, List<Entry> entries, int page, IntConsumer turn) {
		int pages = Math.max(1, (entries.size() + Menu.PAGE - 1) / Menu.PAGE), shown = Math.clamp(page, 0, pages - 1);
		for (int i = 0; i < Menu.PAGE && shown * Menu.PAGE + i < entries.size(); i++) {
			Entry entry = entries.get(shown * Menu.PAGE + i);
			menu.set(i, entry.icon, entry.handler);
		}
		if (shown > 0) menu.set(PREVIOUS, button("arrow", "previous"), (click, held) -> turn.accept(shown - 1));
		if (shown < pages - 1) menu.set(NEXT, button("arrow", "next"), (click, held) -> turn.accept(shown + 1));
	}

	/** The item that looks like a sprite. Not every sprite has one: menus can only show items. */
	private static String item(Glyph.Sprite sprite) {
		String name = sprite.sprite().value().replaceFirst("^(item|block)/", "");
		String item = ICONS.getProperty(name, name);
		return sprite.sprite().namespace().equals("minecraft") ? item : sprite.sprite().namespace() + ":" + item;
	}

	private static Properties icons() {
		Properties icons = new Properties();
		try (var in = Menus.class.getResourceAsStream("/icons.properties")) {
			icons.load(in);
		} catch (IOException e) {
			throw new UncheckedIOException(e);
		}
		return icons;
	}

	private Menu.Icon emojiIcon(Emoji emoji, boolean glow, List<Component> lore) {
		String item = emoji.glyph() instanceof Glyph.Sprite sprite ? item(sprite) : null;
		Component name = Component.textOfChildren(Headmoji.component(emoji, false), Component.text(" " + emoji.typed(), NamedTextColor.WHITE));
		return new Menu.Icon(item, item == null ? emoji.glyph() : null, plain(name), lore, glow);
	}

	private Menu.Icon packIcon(Pack pack, List<Component> lore) {
		return packIcon(pack.icon(), pack.emojis().isEmpty() ? null : pack.emojis().values().iterator().next().glyph(), pack.name(), lore);
	}

	private Menu.Icon packIcon(@Nullable String icon, @Nullable Glyph first, String name, List<Component> lore) {
		Component title = plain(Component.text(name, NamedTextColor.YELLOW));
		Glyph glyph = icon == null ? first : Glyph.parse(icon, true);
		if (glyph instanceof Glyph.Head) return new Menu.Icon(null, glyph, title, lore, false);
		if (glyph instanceof Glyph.Sprite sprite && icon == null) return new Menu.Icon(item(sprite), null, title, lore, false);
		return new Menu.Icon(icon == null ? "chest" : icon.replaceFirst("^(item|block)/", ""), null, title, lore, false);
	}

	// For players

	/** All packs a player can see. */
	void picker(User user, int page) {
		headmoji.refreshCompletions(user);
		Menu menu = new Menu(text("menu-title"));
		List<Entry> entries = new ArrayList<>();
		for (Pack pack : headmoji.packs()) {
			if (pack.hidden() && !user.isAdmin()) continue;
			boolean open = headmoji.mayUse(user, pack);
			List<Component> lore = new ArrayList<>();
			if (!pack.description().isEmpty()) lore.add(plain(Component.text(pack.description(), NamedTextColor.GRAY)));
			lore.add(text("emoji-count", "count", pack.emojis().size()));
			lore.add(text(open ? "hint-open" : "pack-locked"));
			entries.add(new Entry(packIcon(pack, lore), (click, held) -> {
				if (headmoji.mayUse(user, pack)) {
					pack(user, pack.id(), 0);
				} else {
					done(user, false);
					user.send(headmoji.config().message("locked", "pack", pack.name()));
				}
			}));
		}
		page(user, menu, entries, page, p -> picker(user, p));
		menu.set(LEFT, button("nether_star", "favorites"), (click, held) -> favorites(user, 0));
		menu.set(RIGHT, button("spyglass", "search"), (click, held) -> headmoji.ask(user, "ask-search", query -> search(user, query, 0)));
		open(user, menu);
	}

	private void pack(User user, String id, int page) {
		Pack pack = headmoji.pack(id);
		if (pack == null || !headmoji.mayUse(user, pack)) {
			picker(user, 0);
			return;
		}
		emojis(user, Component.text(pack.name()), List.copyOf(pack.emojis().values()), page, p -> pack(user, id, p));
	}

	void favorites(User user, int page) {
		List<Emoji> usable = headmoji.usable(user);
		List<Emoji> emojis = new ArrayList<>();
		for (String code : headmoji.favorites.of(user.id())) usable.stream().filter(e -> e.code().equals(code)).findFirst().ifPresent(emojis::add);
		emojis(user, text("menu-favorites"), emojis, page, p -> favorites(user, p));
	}

	void search(User user, String query, int page) {
		String wanted = query.toLowerCase(Locale.ROOT).replace(":", "").strip();
		List<Emoji> emojis = headmoji.usable(user).stream().filter(e -> e.code().contains(wanted)).toList();
		if (emojis.isEmpty()) {
			done(user, false);
			user.send(headmoji.config().message("nothing-found", "query", query));
			return;
		}
		emojis(user, text("menu-search", "query", query), emojis, page, p -> search(user, query, p));
	}

	private void emojis(User user, Component title, List<Emoji> emojis, int page, IntConsumer turn) {
		Menu menu = new Menu(title);
		List<String> favorites = headmoji.favorites.of(user.id());
		List<Entry> entries = new ArrayList<>();
		for (Emoji emoji : emojis) {
			boolean favorite = favorites.contains(emoji.code());
			entries.add(new Entry(emojiIcon(emoji, favorite, List.of(text("hint-send"), text(favorite ? "hint-unfavorite" : "hint-favorite"))), (click, held) -> {
				if (click == Menu.Click.RIGHT) {
					boolean now = headmoji.favorites.toggle(user.id(), emoji.code());
					user.send(headmoji.config().message(now ? "favorite-added" : "favorite-removed", "emoji", Headmoji.component(emoji, false)));
					turn.accept(page);
				} else {
					user.closeMenu();
					user.chat(emoji.typed());
				}
			}));
		}
		page(user, menu, entries, page, turn);
		if (entries.isEmpty()) menu.set(22, button("gray_dye", "favorites-empty"), null);
		menu.set(MIDDLE, button("oak_door", "back"), (click, held) -> picker(user, 0));
		open(user, menu);
	}

	// For admins

	void admin(User user, int page) {
		Menu menu = new Menu(text("menu-admin"));
		List<Entry> entries = new ArrayList<>();
		for (Pack pack : headmoji.packs()) {
			List<Component> lore = new ArrayList<>();
			lore.add(text("emoji-count", "count", pack.emojis().size()));
			lore.add(text("set-access", "state", text(pack.restricted() ? "state-restricted" : "state-everyone")));
			lore.add(text("set-visible", "state", text(pack.hidden() ? "state-hidden" : "state-visible")));
			lore.add(text("hint-open"));
			lore.add(text("hint-settings"));
			entries.add(new Entry(packIcon(pack, lore), (click, held) -> {
				if (click == Menu.Click.SHIFT) settings(user, pack.id());
				else edit(user, pack.id(), 0);
			}));
		}
		page(user, menu, entries, page, p -> admin(user, p));
		menu.set(LEFT, button("writable_book", "create-pack"), (click, held) -> headmoji.ask(user, "ask-pack-name", name -> {
			String id = create(user, name);
			if (id != null) edit(user, id, 0);
		}));
		menu.set(RIGHT, button("bookshelf", "browse"), (click, held) -> browse(user));
		open(user, menu);
	}

	/** Creates an empty pack and tells the sender how it went. */
	@Nullable String create(Sender sender, String name) {
		String id = Pack.idOf(name);
		if (id == null) {
			sender.send(headmoji.config().message("pack-bad-name"));
			return null;
		}
		if (headmoji.pack(id) != null) {
			sender.send(headmoji.config().message("pack-exists", "pack", id));
			return null;
		}
		if (!headmoji.attempt(sender, () -> headmoji.save(Pack.empty(id, name.strip())))) return null;
		sender.send(headmoji.config().message("pack-created", "pack", id));
		return id;
	}

	/** Adds an emoji to a pack and tells the sender how it went. */
	boolean add(Sender sender, String packId, String rawCode, String texture, boolean hat) {
		Config config = headmoji.config();
		Pack pack = headmoji.pack(packId);
		String code = rawCode.toLowerCase(Locale.ROOT).replace(":", "");
		Glyph glyph = Glyph.parse(texture, hat);
		if (pack == null) sender.send(config.message("pack-unknown", "pack", packId));
		else if (!Emoji.CODE.matcher(code).matches()) sender.send(config.message("emoji-bad-code"));
		else if (pack.emojis().containsKey(code)) sender.send(config.message("emoji-exists", "code", ":" + code + ":", "pack", pack.name()));
		else if (glyph == null) sender.send(config.message("emoji-bad-texture"));
		else {
			Emoji emoji = new Emoji(code, packId, glyph);
			if (!headmoji.attempt(sender, () -> headmoji.edit(packId, p -> p.with(emoji)))) return false;
			sender.send(config.message("emoji-added", "emoji", Headmoji.component(emoji, false), "code", emoji.typed(), "pack", pack.name()));
			return true;
		}
		return false;
	}

	private void edit(User user, String id, int page) {
		Pack pack = headmoji.pack(id);
		if (pack == null) {
			admin(user, 0);
			return;
		}
		Menu menu = new Menu(Component.text(pack.name()));
		List<Entry> entries = new ArrayList<>();
		for (Emoji emoji : pack.emojis().values()) {
			List<Component> lore = new ArrayList<>();
			if (emoji.glyph() instanceof Glyph.Head head) lore.add(text("hint-hat", "state", text(head.hat() ? "state-on" : "state-off")));
			lore.add(text("hint-delete"));
			entries.add(new Entry(emojiIcon(emoji, false, lore), (click, held) -> {
				if (click == Menu.Click.RIGHT) {
					confirm(user, emoji.typed(), () -> {
						if (headmoji.attempt(user, () -> headmoji.edit(id, p -> p.without(emoji.code())))) {
							user.send(headmoji.config().message("emoji-removed", "code", emoji.typed(), "pack", pack.name()));
						}
						edit(user, id, page);
					}, () -> edit(user, id, page));
				} else if (emoji.glyph() instanceof Glyph.Head head) {
					Emoji changed = new Emoji(emoji.code(), id, new Glyph.Head(head.hash(), !head.hat()));
					headmoji.attempt(user, () -> headmoji.edit(id, p -> p.with(changed)));
					edit(user, id, page);
				}
			}));
		}
		page(user, menu, entries, page, p -> edit(user, id, p));
		menu.set(LEFT, button("comparator", "menu-settings", "pack", pack.name()), (click, held) -> settings(user, id));
		menu.set(MIDDLE, button("oak_door", "back"), (click, held) -> admin(user, 0));
		menu.set(RIGHT, button("writable_book", "create-emoji"), (click, held) -> headmoji.ask(user, "ask-code", raw -> {
			String code = raw.toLowerCase(Locale.ROOT).replace(":", "");
			if (!Emoji.CODE.matcher(code).matches()) {
				user.send(headmoji.config().message("emoji-bad-code"));
				return;
			}
			headmoji.ask(user, "ask-texture", texture -> {
				if (add(user, id, code, texture, true)) edit(user, id, Integer.MAX_VALUE);
			}, "code", ":" + code + ":");
		}));
		open(user, menu);
	}

	private void settings(User user, String id) {
		Pack pack = headmoji.pack(id);
		if (pack == null) {
			admin(user, 0);
			return;
		}
		Menu menu = new Menu(text("menu-settings", "pack", pack.name()));
		Menu.Icon icon = packIcon(pack, List.of(text("set-icon-hint")));
		menu.set(11, new Menu.Icon(icon.item(), icon.glyph(), text("set-icon"), icon.lore(), false), (click, held) -> {
			if (held == null) return;
			headmoji.attempt(user, () -> headmoji.edit(id, p -> p.withIcon(held)));
			settings(user, id);
		});
		menu.set(12, button("name_tag", "set-name"), (click, held) -> headmoji.ask(user, "ask-pack-name", name -> {
			if (name.isEmpty() || name.length() > LONGEST_NAME) user.send(headmoji.config().message("pack-bad-name"));
			else headmoji.attempt(user, () -> headmoji.edit(id, p -> p.withName(name)));
			settings(user, id);
		}));
		menu.set(13, new Menu.Icon(pack.restricted() ? "iron_door" : "oak_door", null, text("set-access", "state", text(pack.restricted() ? "state-restricted" : "state-everyone")),
				List.of(text("set-access-hint", "permission", pack.permission())), false), (click, held) -> {
			headmoji.attempt(user, () -> headmoji.edit(id, p -> p.withAccess(!p.restricted(), p.hidden())));
			settings(user, id);
		});
		menu.set(14, new Menu.Icon(pack.hidden() ? "ender_pearl" : "ender_eye", null, text("set-visible", "state", text(pack.hidden() ? "state-hidden" : "state-visible")),
				List.of(text("set-visible-hint")), false), (click, held) -> {
			headmoji.attempt(user, () -> headmoji.edit(id, p -> p.withAccess(p.restricted(), !p.hidden())));
			settings(user, id);
		});
		menu.set(15, button("lava_bucket", "delete"), (click, held) -> confirm(user, pack.name(), () -> {
			if (headmoji.attempt(user, () -> headmoji.delete(id))) user.send(headmoji.config().message("pack-deleted", "pack", pack.name()));
			admin(user, 0);
		}, () -> settings(user, id)));
		menu.set(MIDDLE, button("oak_door", "back"), (click, held) -> edit(user, id, 0));
		open(user, menu);
	}

	private void confirm(User user, String name, Runnable yes, Runnable no) {
		Menu menu = new Menu(text("menu-confirm", "name", name));
		menu.set(20, button("lime_concrete", "keep"), (click, held) -> no.run());
		menu.set(24, button("red_concrete", "delete"), (click, held) -> yes.run());
		open(user, menu);
	}

	// Pack browser

	void browse(User user) {
		headmoji.platform.async(() -> {
			List<Browser.Entry> entries = new ArrayList<>();
			try {
				String index = headmoji.config().index;
				if (!index.isEmpty()) {
					try {
						entries.addAll(headmoji.browser.remote(index));
					} catch (IOException e) {
						headmoji.failed(user, e);
					}
				}
				for (Browser.Entry entry : headmoji.browser.bundled()) if (entries.stream().noneMatch(e -> e.id().equals(entry.id()))) entries.add(entry);
			} catch (IOException e) {
				headmoji.failed(user, e);
			}
			headmoji.platform.run(user, () -> browse(user, entries, 0));
		});
	}

	private void browse(User user, List<Browser.Entry> all, int page) {
		Menu menu = new Menu(text("menu-browser"));
		List<Entry> entries = new ArrayList<>();
		for (Browser.Entry entry : all) {
			Pack installed = headmoji.pack(entry.id());
			List<Component> lore = new ArrayList<>();
			if (!entry.description().isEmpty()) lore.add(plain(Component.text(entry.description(), NamedTextColor.GRAY)));
			lore.add(text("emoji-count", "count", entry.emojis()));
			if (installed != null) lore.add(text("installed"));
			lore.add(text(installed == null ? "hint-install" : installed.version() < entry.version() ? "hint-update" : "hint-reinstall"));
			if (installed != null) lore.add(text("hint-uninstall"));
			Menu.Icon icon = packIcon(entry.icon(), null, entry.name(), lore);
			entries.add(new Entry(new Menu.Icon(icon.item(), icon.glyph(), icon.name(), lore, installed != null), (click, held) -> {
				if (click == Menu.Click.RIGHT) {
					if (headmoji.pack(entry.id()) == null) return;
					confirm(user, entry.name(), () -> {
						if (headmoji.attempt(user, () -> headmoji.delete(entry.id()))) user.send(headmoji.config().message("pack-deleted", "pack", entry.name()));
						browse(user, all, page);
					}, () -> browse(user, all, page));
					return;
				}
				headmoji.platform.async(() -> {
					boolean ok = headmoji.attempt(user, () -> headmoji.install(entry));
					Pack now = headmoji.pack(entry.id());
					if (ok && now != null) user.send(headmoji.config().message("pack-installed", "pack", now.name(), "emojis", now.emojis().size()));
					headmoji.platform.run(user, () -> {
						done(user, ok);
						browse(user, all, page);
					});
				});
			}));
		}
		page(user, menu, entries, page, p -> browse(user, all, p));
		menu.set(MIDDLE, button("oak_door", "back"), (click, held) -> admin(user, 0));
		open(user, menu);
	}
}
