package dev.headmoji.fabric;

import com.mojang.authlib.properties.Property;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import dev.headmoji.core.Commands;
import dev.headmoji.core.Completions;
import dev.headmoji.core.Glyph;
import dev.headmoji.core.Emoji;
import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Platform;
import dev.headmoji.core.User;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.message.v1.ServerMessageDecoratorEvent;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class HeadmojiMod implements net.fabricmc.api.ModInitializer, Platform {
	private static final Logger LOG = LoggerFactory.getLogger("Headmoji");
	private static final int REFRESH_TICKS = 30 * 20;

	private static volatile @Nullable Headmoji headmoji;
	private static volatile @Nullable MinecraftServer server;

	@Override
	public void onInitialize() {
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, selection) -> {
			for (var command : new Commands<>(() -> headmoji, new CommandKit()).all()) dispatcher.register(command);
		});
		ServerLifecycleEvents.SERVER_STARTING.register(starting -> {
			server = starting;
			try {
				headmoji = new Headmoji(this);
				LOG.info("{} emojis in {} packs", headmoji.count(), headmoji.packs().size());
			} catch (IOException e) {
				LOG.error("Could not start", e);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(HeadmojiMod::completeCommands);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((reloaded, resources, success) -> completeCommands(reloaded));
		ServerLifecycleEvents.SERVER_STOPPED.register(stopped -> {
			if (headmoji != null) headmoji.saveFavorites();
			headmoji = null;
			server = null;
			Text.forget();
			Preload.forget();
		});
		ServerTickEvents.END_SERVER_TICK.register(ticking -> {
			Preload.tick(ticking);
			if (headmoji == null || ticking.getTickCount() % REFRESH_TICKS != 0) return;
			online().forEach(headmoji::refresh);
			async(headmoji::saveFavorites);
		});
		ServerPlayConnectionEvents.JOIN.register((connection, sender, joined) -> {
			if (headmoji != null) headmoji.join(new FabricUser(connection.player));
		});
		ServerPlayConnectionEvents.DISCONNECT.register((connection, left) -> {
			if (headmoji != null) headmoji.quit(new FabricUser(connection.player));
		});
		ServerMessageDecoratorEvent.EVENT.register(ServerMessageDecoratorEvent.CONTENT_PHASE, (player, message) -> {
			if (player == null || headmoji == null) return message;
			Headmoji.Typed typed = headmoji.typed(new FabricUser(player));
			return Text.replace(message, typed::scan, HeadmojiMod::inChat);
		});
		ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, player, type) -> headmoji == null || !headmoji.answer(new FabricUser(player), message.signedContent()));
	}

	/** In singleplayer text is not written into packets, which is when it would be drawn. */
	private static Component inChat(Emoji emoji) {
		return server != null && server.isDedicatedServer() ? Text.marked(emoji) : Text.emoji(emoji, true);
	}

	static @Nullable Headmoji headmoji() {
		return headmoji;
	}

	static MinecraftServer server() {
		return server;
	}

	public static String command(ServerPlayer player, String command) {
		return headmoji == null ? command : headmoji.command(new FabricUser(player), command, false);
	}

	/** The name an item gets in an anvil. The same instance comes back if the player may use all of it. */
	public static Component rename(ServerPlayer player, Component name) {
		if (headmoji == null) return name;
		String text = name.getString(), now = headmoji.guard(new FabricUser(player), text);
		return now.equals(text) ? name : Component.literal(now).setStyle(name.getStyle());
	}

	private static void completeCommands(MinecraftServer server) {
		if (headmoji != null) CommandKit.complete(server);
	}

	/** The emojis for the last word a player typed into a command. */
	static CompletableFuture<Suggestions> suggest(@Nullable ServerPlayer player, SuggestionsBuilder builder) {
		List<String> found = player == null || headmoji == null ? List.of() : headmoji.complete(new FabricUser(player), builder.getInput());
		if (found.isEmpty()) return builder.buildFuture();
		var word = builder.createOffset(Completions.wordStart(builder.getInput()));
		for (String completion : found) {
			var emoji = headmoji.find(completion.substring(1, completion.length() - 1).toLowerCase(Locale.ROOT));
			if (emoji == null) word.suggest(completion);
			else word.suggest(completion, Text.emoji(emoji, false));
		}
		return word.buildFuture();
	}

	// Platform

	@Override
	public Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("headmoji");
	}

	@Override
	public String version() {
		return FabricLoader.getInstance().getModContainer("headmoji").orElseThrow().getMetadata().getVersion().getFriendlyString();
	}

	@Override
	public Collection<? extends User> online() {
		return server == null || server.getPlayerList() == null ? List.of() : server.getPlayerList().getPlayers().stream().map(FabricUser::new).toList();
	}

	@Override
	public Glyph.@Nullable Player head(String name) {
		ServerPlayer player = server == null || server.getPlayerList() == null ? null : server.getPlayerList().getPlayerByName(name);
		if (player == null) return null;
		var profile = player.getGameProfile();
		String textures = profile.properties().get("textures").stream().findFirst().map(Property::value).orElse(null);
		return new Glyph.Player(profile.name(), profile.id(), textures);
	}

	@Override
	public void run(User user, Runnable task) {
		MinecraftServer running = server;
		if (running == null) return;
		// Always later, never in the middle of handling a click or a message.
		running.schedule(running.wrapRunnable(() -> {
			if (!((FabricUser) user).player().hasDisconnected()) task.run();
		}));
	}

	@Override
	public void async(Runnable task) {
		Util.ioPool().execute(task);
	}

	@Override
	public void info(String message) {
		LOG.info(message);
	}

	@Override
	public void warn(String message) {
		LOG.warn(message);
	}
}
