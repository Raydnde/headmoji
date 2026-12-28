package dev.headmoji.fabric;

import dev.headmoji.core.Menu;
import dev.headmoji.core.User;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.kyori.adventure.text.Component;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.network.protocol.game.ClientboundCustomChatCompletionsPacket;
import net.minecraft.network.protocol.game.ClientboundCustomChatCompletionsPacket.Action;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleMenuProvider;

record FabricUser(ServerPlayer player) implements User {
	@Override
	public UUID id() {
		return player.getUUID();
	}

	@Override
	public String name() {
		return player.getGameProfile().name();
	}

	@Override
	public void send(Component message) {
		player.sendSystemMessage(Text.vanilla(message));
	}

	@Override
	public boolean isAdmin() {
		return Permissions.check(player, "headmoji.admin", FabricSender.ADMIN_LEVEL);
	}

	@Override
	public boolean has(String permission, boolean fallback) {
		return Permissions.check(player, permission, fallback);
	}

	/** Fabric knows no vanished players. */
	@Override
	public boolean sees(User other) {
		return true;
	}

	@Override
	public void open(Menu menu) {
		player.openMenu(new SimpleMenuProvider((id, inventory, opener) -> new MenuScreen(id, inventory, menu), Text.vanilla(menu.title)));
	}

	@Override
	public void closeMenu() {
		player.closeContainer();
	}

	/** Goes out without a signature, like /say, since the player's client never signed it. */
	@Override
	public void chat(String text) {
		var server = HeadmojiMod.server();
		var decorated = server.getChatDecorator().decorate(player, net.minecraft.network.chat.Component.literal(text));
		server.getPlayerList().broadcastChatMessage(PlayerChatMessage.system(text).withUnsignedContent(decorated), player, ChatType.bind(ChatType.CHAT, player));
	}

	@Override
	public void sound(Sound sound) {
		var event = switch (sound) {
			case CLICK -> SoundEvents.UI_BUTTON_CLICK;
			case DONE -> net.minecraft.core.registries.BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.EXPERIENCE_ORB_PICKUP);
			case NO -> SoundEvents.NOTE_BLOCK_BASS;
		};
		player.connection.send(new ClientboundSoundPacket(event, SoundSource.MASTER, player.getX(), player.getY(), player.getZ(), 0.3f, 1f, player.getRandom().nextLong()));
	}

	@Override
	public void preload(Component text, int delayTicks) {
		Preload.show(player, Text.vanilla(text), delayTicks);
	}

	@Override
	public void completions(Collection<String> remove, Collection<String> add) {
		if (!remove.isEmpty()) player.connection.send(new ClientboundCustomChatCompletionsPacket(Action.REMOVE, List.copyOf(remove)));
		if (!add.isEmpty()) player.connection.send(new ClientboundCustomChatCompletionsPacket(Action.ADD, List.copyOf(add)));
	}
}
