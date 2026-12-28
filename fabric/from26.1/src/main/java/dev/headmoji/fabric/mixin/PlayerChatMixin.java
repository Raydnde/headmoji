package dev.headmoji.fabric.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.headmoji.fabric.SignedChat;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class PlayerChatMixin {
	@ModifyExpressionValue(method = "sendPlayerChatMessage", at = @At(value = "NEW", target = "net/minecraft/network/protocol/game/ClientboundPlayerChatPacket"))
	private ClientboundPlayerChatPacket headmoji$signed(ClientboundPlayerChatPacket packet) {
		return SignedChat.draw(packet);
	}
}
