package dev.headmoji.fabric.mixin;

import dev.headmoji.fabric.HeadmojiMod;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Commands without signed text: those of mods. /msg and the like are signed and go through the chat decorator instead. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerMixin {
	@Shadow
	public ServerPlayer player;

	@ModifyVariable(method = "performUnsignedChatCommand", at = @At("HEAD"), argsOnly = true)
	private String headmoji$command(String command) {
		return HeadmojiMod.command(player, command);
	}
}
