package dev.headmoji.fabric.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.headmoji.fabric.Text;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Draws tokens in all text the server sends. The "trusted" codecs are those of server to client packets: messages, titles, tab list,
 * scoreboard, boss bars, entity names, text displays. Items use another one, so what a player holds stays as it is.
 */
@Mixin(ComponentSerialization.class)
abstract class ComponentSerializationMixin {
	@ModifyExpressionValue(method = "<clinit>", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/codec/ByteBufCodecs;fromCodecWithRegistriesTrusted(Lcom/mojang/serialization/Codec;)Lnet/minecraft/network/codec/StreamCodec;"))
	private static <B extends ByteBuf> StreamCodec<B, Component> headmoji$text(StreamCodec<B, Component> codec) {
		return Text.drawing(codec);
	}

	@ModifyExpressionValue(method = "<clinit>", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/network/codec/ByteBufCodecs;fromCodecTrusted(Lcom/mojang/serialization/Codec;)Lnet/minecraft/network/codec/StreamCodec;"))
	private static <B extends ByteBuf> StreamCodec<B, Component> headmoji$contextFreeText(StreamCodec<B, Component> codec) {
		return Text.drawing(codec);
	}
}
