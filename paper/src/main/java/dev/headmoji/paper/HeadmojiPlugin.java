package dev.headmoji.paper;

import com.destroystokyo.paper.event.brigadier.AsyncPlayerSendCommandsEvent;
import com.destroystokyo.paper.event.server.AsyncTabCompleteEvent;
import dev.headmoji.core.Commands;
import dev.headmoji.core.Emoji;
import dev.headmoji.core.Glyph;
import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Menu;
import dev.headmoji.core.Platform;
import dev.headmoji.core.User;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.event.player.AsyncChatCommandDecorateEvent;
import io.papermc.paper.event.player.AsyncChatEvent;
import io.papermc.paper.plugin.lifecycle.event.types.LifecycleEvents;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.TimeUnit;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerHideEntityEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerShowEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.java.JavaPlugin;
import org.jspecify.annotations.Nullable;

public final class HeadmojiPlugin extends JavaPlugin implements Platform, Listener {
	private Headmoji headmoji;
	private FreeText freeText;
	private boolean drawsPackets;

	@Override
	public void onEnable() {
		try {
			freeText = new FreeText();
			headmoji = new Headmoji(this);
		} catch (IOException | ReflectiveOperationException e) {
			getSLF4JLogger().error("Could not start", e);
			getServer().getPluginManager().disablePlugin(this);
			return;
		}
		getServer().getPluginManager().registerEvents(this, this);
		getLifecycleManager().registerEventHandler(LifecycleEvents.COMMANDS, event -> {
			for (var command : new Commands<CommandSourceStack>(() -> headmoji, source -> PaperSender.of(this, source.getSender())).all()) {
				event.registrar().register(command.build(), "Headmoji");
			}
		});
		try {
			Packets.listen(headmoji);
			drawsPackets = true;
		} catch (ReflectiveOperationException | LinkageError e) {
			getSLF4JLogger().warn("This server version is unknown: emojis work in chat, but <emoji:code> in other places does not", e);
		}
		if (getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) new Placeholders(this).register();
		getServer().getAsyncScheduler().runAtFixedRate(this, task -> {
			online().forEach(headmoji::refresh);
			headmoji.saveFavorites();
		}, 30, 30, TimeUnit.SECONDS);
		getSLF4JLogger().info("{} emojis in {} packs", headmoji.count(), headmoji.packs().size());
	}

	@Override
	public void onDisable() {
		Packets.stop();
		if (headmoji == null) return;
		for (Player player : getServer().getOnlinePlayers()) {
			if (isMenu(player.getOpenInventory().getTopInventory().getHolder(false))) player.closeInventory();
		}
		headmoji.saveFavorites();
	}

	Headmoji headmoji() {
		return headmoji;
	}

	private PaperUser user(Player player) {
		return new PaperUser(this, player);
	}

	// Chat

	/** The answer to a question of a menu never reaches chat, nor any other plugin. And no other plugin gets a token the player may not use. */
	@EventHandler(priority = EventPriority.LOWEST)
	public void onAnswer(AsyncChatEvent event) {
		PaperUser user = user(event.getPlayer());
		if (headmoji.isAsked(user) && headmoji.answer(user, PlainTextComponentSerializer.plainText().serialize(event.originalMessage()))) event.setCancelled(true);
		else event.message(Text.guard(event.message(), headmoji, user));
	}

	private Component inChat(Emoji emoji) {
		return drawsPackets ? Text.marked(emoji) : Headmoji.component(emoji, true);
	}

	/** Late, so that chat filters still see the codes. */
	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	public void onChat(AsyncChatEvent event) {
		Headmoji.Typed typed = headmoji.typed(user(event.getPlayer()));
		event.message(Text.replace(event.message(), typed::scan, this::inChat));
	}

	/** /msg, /me, /say, /teammsg. */
	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	public void onMessageCommand(AsyncChatCommandDecorateEvent event) {
		Player player = event.player();
		if (player == null) return;
		Headmoji.Typed typed = headmoji.typed(user(player));
		event.result(Text.replace(event.result(), typed::scan, this::inChat));
	}

	@EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
	public void onCommand(PlayerCommandPreprocessEvent event) {
		String typed = event.getMessage();
		int space = typed.indexOf(' ');
		if (space < 0) return;
		Command command = getServer().getCommandMap().getCommand(typed.substring(1, space));
		boolean decorated = command != null && command.getClass().getSimpleName().equals("VanillaCommandWrapper");
		String changed = headmoji.command(user(event.getPlayer()), typed, decorated);
		if (!changed.equals(typed)) event.setMessage(changed);
	}

	/** What is named here is drawn once it is a mob, an opened chest or in a death message. */
	@EventHandler(priority = EventPriority.HIGHEST)
	public void onRename(PrepareAnvilEvent event) {
		ItemStack result = event.getResult(), before = event.getInventory().getFirstItem();
		if (result == null || !result.hasItemMeta() || !(event.getView().getPlayer() instanceof Player player)) return;
		ItemMeta meta = result.getItemMeta();
		Component name = meta.displayName();
		// A name the item already had was given by somebody who may.
		if (name == null || before != null && before.hasItemMeta() && name.equals(before.getItemMeta().displayName())) return;
		Component now = Text.guard(name, headmoji, user(player));
		if (now == name) return;
		meta.displayName(now);
		result.setItemMeta(meta);
		event.setResult(result);
	}

	// Tab completion

	/** Makes the client ask the server while a message is typed into a command. The tree of this event is a copy. */
	@EventHandler
	public void onCommandTree(AsyncPlayerSendCommandsEvent<?> event) {
		if (headmoji.config().completion) freeText.complete(event.getCommandNode());
	}

	@EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
	public void onTabComplete(AsyncTabCompleteEvent event) {
		if (event.isHandled() || !event.isCommand() || !(event.getSender() instanceof Player player)) return;
		List<String> found = headmoji.complete(user(player), event.getBuffer());
		if (found.isEmpty()) return;
		event.completions(found.stream().map(text -> {
			Emoji emoji = headmoji.find(text.substring(1, text.length() - 1).toLowerCase(java.util.Locale.ROOT));
			return AsyncTabCompleteEvent.Completion.completion(text, emoji == null ? null : Headmoji.component(emoji, false));
		}).toList());
		event.setHandled(true);
	}

	@EventHandler
	public void onJoin(PlayerJoinEvent event) {
		headmoji.join(user(event.getPlayer()));
	}

	@EventHandler
	public void onQuit(PlayerQuitEvent event) {
		headmoji.quit(user(event.getPlayer()));
	}

	@EventHandler
	public void onHide(PlayerHideEntityEvent event) {
		if (event.getEntity() instanceof Player hidden) headmoji.headCompletion(user(event.getPlayer()), user(hidden), false);
	}

	@EventHandler
	public void onShow(PlayerShowEntityEvent event) {
		if (event.getEntity() instanceof Player shown && shown.isOnline()) headmoji.headCompletion(user(event.getPlayer()), user(shown), true);
	}

	// Menus

	private static boolean isMenu(@Nullable Object holder) {
		return holder instanceof PaperUser.Holder;
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void onClick(InventoryClickEvent event) {
		if (!(event.getView().getTopInventory().getHolder(false) instanceof PaperUser.Holder holder)) return;
		boolean top = event.getRawSlot() >= 0 && event.getRawSlot() < Menu.SIZE;
		// In their own inventory players may pick up an item, to make it a pack's icon.
		if (!top && event.getAction() != InventoryAction.MOVE_TO_OTHER_INVENTORY && event.getAction() != InventoryAction.COLLECT_TO_CURSOR) return;
		event.setCancelled(true);
		if (!top || !(event.getWhoClicked() instanceof Player player)) return;
		Menu.Click click = switch (event.getClick()) {
			case LEFT -> Menu.Click.LEFT;
			case RIGHT -> Menu.Click.RIGHT;
			case SHIFT_LEFT, SHIFT_RIGHT -> Menu.Click.SHIFT;
			default -> null;
		};
		if (click == null) return;
		String held = PaperUser.describe(event.getCursor());
		int slot = event.getRawSlot();
		// Inventories may not be opened or closed inside the event.
		player.getScheduler().run(this, task -> holder.menu().click(slot, click, held), null);
	}

	@EventHandler(priority = EventPriority.LOWEST)
	public void onDrag(InventoryDragEvent event) {
		if (isMenu(event.getView().getTopInventory().getHolder(false)) && event.getRawSlots().stream().anyMatch(slot -> slot < Menu.SIZE)) event.setCancelled(true);
	}

	// Platform

	@Override
	public Path folder() {
		return getDataFolder().toPath();
	}

	@Override
	public String version() {
		return getPluginMeta().getVersion();
	}

	@Override
	public Collection<? extends User> online() {
		return Bukkit.getOnlinePlayers().stream().map(this::user).toList();
	}

	@Override
	public Glyph.@Nullable Player head(String name) {
		Player player = Bukkit.getPlayerExact(name);
		if (player == null) return null;
		String textures = player.getPlayerProfile().getProperties().stream().filter(p -> p.getName().equals("textures")).map(p -> p.getValue()).findFirst().orElse(null);
		return new Glyph.Player(player.getName(), player.getUniqueId(), textures);
	}

	@Override
	public void run(User user, Runnable task) {
		((PaperUser) user).player().getScheduler().run(this, scheduled -> task.run(), null);
	}

	@Override
	public void async(Runnable task) {
		getServer().getAsyncScheduler().runNow(this, scheduled -> task.run());
	}

	@Override
	public void info(String message) {
		getSLF4JLogger().info(message);
	}

	@Override
	public void warn(String message) {
		getSLF4JLogger().warn(message);
	}
}
