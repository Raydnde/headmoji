package dev.headmoji.fabric;

import dev.headmoji.core.Sender;
import me.lucko.fabric.api.permissions.v0.Permissions;
import net.kyori.adventure.text.Component;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.PermissionLevel;

record FabricSender(CommandSourceStack source) implements Sender {
	/** Those who may use /give and the like. */
	static final PermissionLevel ADMIN_LEVEL = PermissionLevel.GAMEMASTERS;

	static Sender of(CommandSourceStack source) {
		return source.getPlayer() != null ? new FabricUser(source.getPlayer()) : new FabricSender(source);
	}

	@Override
	public void send(Component message) {
		source.sendSystemMessage(Text.vanilla(message));
	}

	@Override
	public boolean isAdmin() {
		return Permissions.check(source, "headmoji.admin", ADMIN_LEVEL);
	}
}
