package dev.headmoji.core;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.format.TextDecoration;
import org.jspecify.annotations.Nullable;

/** The emojis of a server and everything done with them. Safe to call from any thread. */
public final class Headmoji {
	private static final long PROMPT_MILLIS = 60_000;
	/** Until the world around a player who joins is there. */
	private static final int JOIN_TICKS = 40;
	/** Clients forget pictures they did not need for 5 minutes. */
	private static final long PRELOAD_NANOS = 230_000_000_000L;
	private static final int MOST_PRELOADED = 400;

	/** All packs at one moment. When two packs have the same code, the first pack wins. */
	private record State(Config config, Map<String, Pack> packs, Map<String, Emoji> emojis) {
	}

	private record Prompt(long until, Consumer<String> answer) {
	}

	final Platform platform;
	final Browser browser;
	final Favorites favorites;
	final Menus menus;
	private final Path packsFolder;
	private final Limits limits = new Limits();
	private final Map<UUID, Prompt> prompts = new ConcurrentHashMap<>();
	private final Map<UUID, Set<String>> completions = new ConcurrentHashMap<>();
	private final Map<UUID, Long> preloaded = new ConcurrentHashMap<>();
	private final Set<String> warned = ConcurrentHashMap.newKeySet();
	private volatile State state;

	public Headmoji(Platform platform) throws IOException {
		this.platform = platform;
		packsFolder = platform.folder().resolve("packs");
		browser = new Browser(platform.version());
		favorites = new Favorites(platform.folder().resolve("favorites.json"));
		menus = new Menus(this);
		// Only the very first start: a pack somebody deleted stays deleted.
		if (!Files.exists(packsFolder)) {
			Files.createDirectories(packsFolder);
			for (Browser.Entry entry : browser.bundled()) browser.fetch(entry, new ArrayList<>()).save(packsFolder);
		}
		try {
			favorites.load();
		} catch (IOException e) {
			Path file = platform.folder().resolve("favorites.json");
			Files.move(file, file.resolveSibling("favorites.json.broken"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			platform.warn(e.getMessage() + ". Kept it as favorites.json.broken and starting over.");
		}
		reload();
	}

	// State

	public synchronized void reload() throws IOException {
		Config config = Config.load(platform.folder().resolve("config.yml"), platform::warn);
		Map<String, Pack> packs = new LinkedHashMap<>();
		for (Pack pack : Pack.readAll(packsFolder, platform::warn)) packs.put(pack.id(), pack);
		set(config, packs);
	}

	private void set(Config config, Map<String, Pack> packs) {
		Map<String, Emoji> emojis = new HashMap<>();
		for (Pack pack : packs.values()) for (Emoji emoji : pack.emojis().values()) emojis.putIfAbsent(emoji.code(), emoji);
		state = new State(config, packs, emojis);
		platform.online().forEach(this::refreshCompletions);
	}

	public Config config() {
		return state.config;
	}

	public Collection<Pack> packs() {
		return state.packs.values();
	}

	public @Nullable Pack pack(String id) {
		return state.packs.get(id);
	}

	/** Any emoji by its code, whoever may use it; "@name" for a player's head. */
	public @Nullable Emoji find(String code) {
		if (code.startsWith("@")) return head(code.substring(1), true);
		return state.emojis.get(code);
	}

	public int count() {
		return state.emojis.size();
	}

	/** Changes a pack and its file. Does nothing if the pack is gone. */
	synchronized void edit(String id, UnaryOperator<Pack> change) throws IOException {
		Pack pack = state.packs.get(id);
		if (pack != null) save(change.apply(pack));
	}

	synchronized void save(Pack pack) throws IOException {
		if (!state.packs.containsKey(pack.id()) && Files.exists(packsFolder.resolve(pack.id() + ".yml"))) {
			throw new IOException("packs/" + pack.id() + ".yml is there but not loaded. Repair or delete it, then use /headmoji reload");
		}
		keepMistakes(pack.id());
		pack.save(packsFolder);
		List<Pack> all = new ArrayList<>(state.packs.values());
		all.removeIf(old -> old.id().equals(pack.id()));
		all.add(pack);
		all.sort(Pack.ORDER);
		Map<String, Pack> packs = new LinkedHashMap<>();
		for (Pack one : all) packs.put(one.id(), one);
		set(state.config, packs);
	}

	/** Saving writes only what was understood. If the file has more, for example an emoji with a typo, a copy of it stays. */
	private void keepMistakes(String id) throws IOException {
		Path file = packsFolder.resolve(id + ".yml");
		if (!Files.exists(file)) return;
		List<String> problems = new ArrayList<>();
		try {
			Pack.read(id, Files.readString(file), problems);
		} catch (IOException e) {
			problems.add(e.getMessage());
		}
		if (problems.isEmpty()) return;
		Files.copy(file, packsFolder.resolve(id + ".yml.old"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
		platform.warn("packs/" + id + ".yml had mistakes that are gone now. The old file is " + id + ".yml.old");
	}

	synchronized boolean delete(String id) throws IOException {
		if (!state.packs.containsKey(id)) return false;
		Files.deleteIfExists(packsFolder.resolve(id + ".yml"));
		Map<String, Pack> packs = new LinkedHashMap<>(state.packs);
		packs.remove(id);
		set(state.config, packs);
		return true;
	}

	/** Installs or updates a pack of the browser. Who may use it, its icon and the emojis the server added stay. */
	void install(Browser.Entry entry) throws IOException {
		List<String> problems = new ArrayList<>();
		Pack pack = browser.fetch(entry, problems);
		if (pack.emojis().isEmpty()) throw new IOException("the pack has no emojis");
		for (String problem : problems) platform.warn("Pack " + entry.id() + ", " + problem);
		synchronized (this) {
			Pack old = state.packs.get(entry.id());
			if (old != null) {
				pack = pack.withAccess(old.restricted(), old.hidden()).withIcon(old.icon()).withName(old.name());
				for (Emoji emoji : old.emojis().values()) if (!pack.emojis().containsKey(emoji.code())) pack = pack.with(emoji);
			}
			save(new Pack(pack.id(), pack.name(), pack.description(), pack.icon(), pack.restricted(), pack.hidden(), entry.version(), old == null ? pack.order() : old.order(), pack.emojis()));
		}
	}

	// Who may use what

	public boolean mayUse(User user, Pack pack) {
		if (user.isAdmin()) return true;
		return !pack.hidden() && user.has("headmoji.use", true) && (!pack.restricted() || user.has(pack.permission(), false));
	}

	/** The emojis a player may use, in the order of the pack files. */
	List<Emoji> usable(User user) {
		State now = state;
		List<Emoji> out = new ArrayList<>();
		for (Pack pack : now.packs.values()) {
			if (!mayUse(user, pack)) continue;
			for (Emoji emoji : pack.emojis().values()) if (now.emojis.get(emoji.code()) == emoji) out.add(emoji);
		}
		return out;
	}

	private @Nullable Emoji head(String name, boolean anyone) {
		if (!name.matches("[A-Za-z0-9_]{1,16}")) return null;
		Glyph.Player head = platform.head(name);
		if (head == null && anyone) head = new Glyph.Player(name, null, null);
		return head == null ? null : new Emoji(head.name(), "", head);
	}

	/** The emoji a player gets for a code, null if it is none or they may not use it. */
	private @Nullable Emoji allowed(State now, User user, String code) {
		if (!now.config.chat) return null;
		Emoji emoji = now.emojis.get(code);
		if (emoji != null) return mayUse(user, now.packs.get(emoji.pack())) ? emoji : null;
		if (!now.config.playerHeads || !user.has("headmoji.use", true)) return null;
		String name = code.startsWith("@") ? code.substring(1) : code;
		Emoji head = head(name, false);
		return head != null && platform.online().stream().anyMatch(other -> other.name().equalsIgnoreCase(name) && user.sees(other)) ? head : null;
	}

	// Text

	/** Reads what one player typed in one message, keeping count for the limits. */
	public final class Typed implements Function<String, @Nullable Emoji> {
		private final User user;
		private final boolean unlimited;
		private int used;

		private Typed(User user) {
			this.user = user;
			unlimited = user.isAdmin() || user.has("headmoji.bypass.limits", false);
		}

		@Override
		public @Nullable Emoji apply(String code) {
			State now = state;
			Emoji emoji = allowed(now, user, code);
			if (emoji == null || unlimited) return emoji;
			Config config = now.config;
			if (config.perMessage > 0 && used >= config.perMessage) return null;
			if (config.rateEmojis > 0 && !limits.take(user.id(), config.rateEmojis, config.rateSeconds * 1000L, System.currentTimeMillis())) return null;
			used++;
			return emoji;
		}

		/** @return null if the text stays as it is */
		public @Nullable List<Scanner.Piece> scan(String text) {
			return Scanner.typed(text, this);
		}
	}

	/** Starts reading a chat message. */
	public Typed typed(User user) {
		return new Typed(user);
	}

	/** Breaks up the tokens a player may not use, in text of theirs that others get to see. The same instance comes back if there are none. */
	public String guard(User user, String text) {
		if (!Scanner.hasToken(text) || user.isAdmin()) return text;
		State now = state;
		return Scanner.guard(text, code -> allowed(now, user, code) != null);
	}

	/** Text of the server, see {@link Scanner#tokens}. */
	public @Nullable List<Scanner.Piece> tokens(String text) {
		return Scanner.tokens(text, this::find);
	}

	/** The emoji of a text with this insertion, see {@link Mark}. */
	public @Nullable Emoji marked(@Nullable String insertion) {
		if (insertion == null || !Mark.is(insertion)) return null;
		List<Scanner.Piece> pieces = tokens(Mark.token(insertion));
		return pieces == null || pieces.size() != 1 ? null : pieces.getFirst().emoji();
	}

	/**
	 * A command a player sends. Codes become tokens in the commands listed in the config, which survive any plugin that passes
	 * the text on. Tokens the player may not use are broken up in every command.
	 *
	 * @param decorated the game itself passes the text of this command through chat formatting, so codes are handled there
	 */
	public String command(User user, String command, boolean decorated) {
		int space = command.indexOf(' ');
		if (space < 0) return command;
		String label = command.substring(0, space).toLowerCase(Locale.ROOT);
		if (label.startsWith("/")) label = label.substring(1);
		boolean codes = config().chat && !decorated && config().commands.contains(label.substring(label.indexOf(':') + 1));
		String text = command.substring(space);
		if (!codes && !Scanner.hasToken(text)) return command;
		if (!codes && user.isAdmin()) return command;
		List<Scanner.Piece> pieces = new Typed(user).scan(text);
		if (pieces == null) return command;
		StringBuilder out = new StringBuilder(command.substring(0, space));
		for (Scanner.Piece piece : pieces) {
			Emoji emoji = piece.emoji();
			if (emoji == null) out.append(piece.text());
			else out.append(Scanner.TOKEN).append(emoji.pack().isEmpty() ? "@" : "").append(emoji.code()).append('>');
		}
		return out.toString();
	}

	/** An emoji as text. Never tinted, bold or slanted by the text around it. */
	public static Component component(Emoji emoji, boolean inChat) {
		Style.Builder style = Style.style().color(NamedTextColor.WHITE);
		for (TextDecoration decoration : TextDecoration.values()) style.decoration(decoration, false);
		if (inChat) {
			style.hoverEvent(HoverEvent.showText(Component.text(emoji.typed(), NamedTextColor.GRAY)));
			style.clickEvent(ClickEvent.suggestCommand(emoji.typed()));
			style.insertion(emoji.typed());
		}
		return Component.object(emoji.glyph().contents()).style(style.build());
	}

	// Players

	public void join(User user) {
		// Whatever was sent before belongs to an earlier connection.
		completions.remove(user.id());
		refreshCompletions(user);
		preload(user, JOIN_TICKS);
		headCompletion(user, true);
	}

	public void quit(User user) {
		prompts.remove(user.id());
		completions.remove(user.id());
		preloaded.remove(user.id());
		limits.forget(user.id());
		headCompletion(user, false);
	}

	/** Called now and then: what a player may use and what their client has loaded stays up to date. */
	public void refresh(User user) {
		refreshCompletions(user);
		Long last = preloaded.get(user.id());
		if (last != null && System.nanoTime() - last > PRELOAD_NANOS) preload(user, 0);
	}

	/** A client loads the picture of a head when it first sees it and shows a default skin until then. So it gets to see them early. */
	private void preload(User user, int delay) {
		// Bedrock players would see the text.
		if (user.id().getMostSignificantBits() == 0) return;
		preloaded.put(user.id(), System.nanoTime());
		List<Component> heads = usable(user).stream().filter(emoji -> emoji.glyph() instanceof Glyph.Head).limit(MOST_PRELOADED).map(emoji -> component(emoji, false)).toList();
		if (!heads.isEmpty()) user.preload(Component.text().append(heads).build(), delay);
	}

	/** Everyone else can complete :name: of a player who joined, and no longer once they left. */
	private void headCompletion(User who, boolean joined) {
		if (!config().completion || !config().playerHeads) return;
		for (User other : platform.online()) if (!other.id().equals(who.id())) headCompletion(other, who, joined && other.sees(who));
	}

	/** One player can complete the head of another from now on, or no longer. */
	public void headCompletion(User user, User who, boolean visible) {
		if (visible && (!config().chat || !config().completion || !config().playerHeads || !user.has("headmoji.use", true))) return;
		String completion = ":" + who.name() + ":";
		Set<String> sent = completions.get(user.id());
		if (sent == null || !(visible ? sent.add(completion) : sent.remove(completion))) return;
		user.completions(visible ? List.of() : List.of(completion), visible ? List.of(completion) : List.of());
	}

	/** What a player can complete: their emojis, ranked, and the heads of who is online. */
	List<String> completions(User user) {
		if (!config().completion || !config().chat) return List.of();
		// What stands at the top of its pack is the most important.
		Map<Emoji, Integer> place = new HashMap<>();
		for (Pack pack : packs()) {
			int i = 0;
			for (Emoji emoji : pack.emojis().values()) place.put(emoji, i++);
		}
		List<Emoji> usable = usable(user);
		usable.sort(java.util.Comparator.comparing(place::get, java.util.Comparator.nullsLast(java.util.Comparator.naturalOrder())));
		List<String> out = new ArrayList<>(Completions.ranked(usable.stream().map(Emoji::code).toList()));
		if (config().playerHeads && user.has("headmoji.use", true)) for (User other : platform.online()) if (user.sees(other)) out.add(":" + other.name() + ":");
		return out;
	}

	/** Tells the client what changed since the last time. */
	public void refreshCompletions(User user) {
		Set<String> now = ConcurrentHashMap.newKeySet();
		now.addAll(completions(user));
		Set<String> before = completions.put(user.id(), now);
		Set<String> remove = before == null ? new HashSet<>() : new HashSet<>(before), add = new HashSet<>(now);
		remove.removeAll(now);
		if (before != null) add.removeAll(before);
		if (!remove.isEmpty() || !add.isEmpty()) user.completions(remove, add);
	}

	/** Completions inside a command, for the last word of what was typed so far. Empty if that is no emoji code. */
	public List<String> complete(User user, String input) {
		int start = Completions.wordStart(input);
		return start < 0 ? List.of() : Completions.matching(completions(user), input.substring(start));
	}

	/** Asks a player something; the next thing they type in chat is the answer. */
	void ask(User user, String messageKey, Consumer<String> answer, Object... arguments) {
		prompts.put(user.id(), new Prompt(System.currentTimeMillis() + PROMPT_MILLIS, answer));
		user.closeMenu();
		user.send(config().message(messageKey, arguments));
	}

	/** A player who does something else will not answer any more. */
	void forgetQuestion(User user) {
		prompts.remove(user.id());
	}

	/** @return true if the message was the answer to a question, and must not appear in chat */
	public boolean answer(User user, String message) {
		Prompt prompt = prompts.remove(user.id());
		if (prompt == null || System.currentTimeMillis() > prompt.until) return false;
		if (message.strip().equalsIgnoreCase("cancel")) user.send(config().message("cancelled"));
		else platform.run(user, () -> prompt.answer.accept(message.strip()));
		return true;
	}

	public boolean isAsked(User user) {
		Prompt prompt = prompts.get(user.id());
		return prompt != null && System.currentTimeMillis() <= prompt.until;
	}

	// Jobs

	/** Runs later on the player's own thread, see {@link Platform#run}. */
	public void run(User user, Runnable task) {
		platform.run(user, task);
	}

	/** Runs a change that touches files; problems are told to whoever asked for it. */
	boolean attempt(Sender sender, Job job) {
		try {
			job.run();
			return true;
		} catch (IOException e) {
			failed(sender, e);
			return false;
		}
	}

	/** For trouble that would repeat with every packet. */
	public void warnOnce(String message) {
		if (warned.size() < 100 && warned.add(message)) platform.warn(message);
	}

	void failed(Sender sender, IOException e) {
		platform.warn(String.valueOf(e.getMessage()));
		sender.send(config().message("failed", "reason", String.valueOf(e.getMessage())));
	}

	interface Job {
		void run() throws IOException;
	}

	/** Saves favourites if they changed. */
	public void saveFavorites() {
		try {
			favorites.save();
		} catch (IOException e) {
			platform.warn("Could not save favorites.json: " + e.getMessage());
		}
	}
}
