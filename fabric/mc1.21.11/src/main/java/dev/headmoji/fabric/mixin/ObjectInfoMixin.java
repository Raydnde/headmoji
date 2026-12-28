package dev.headmoji.fabric.mixin;

import dev.headmoji.fabric.Text;
import net.minecraft.network.chat.contents.objects.AtlasSprite;
import net.minecraft.network.chat.contents.objects.ObjectInfo;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Logs and chat bridges read :smile: and not [unknown player head]. Newer versions have a field for that. */
@Mixin({PlayerSprite.class, AtlasSprite.class})
abstract class ObjectInfoMixin {
	@Inject(method = "description", at = @At("HEAD"), cancellable = true)
	private void headmoji$code(CallbackInfoReturnable<String> info) {
		String code = Text.code((ObjectInfo) this);
		if (code != null) info.setReturnValue(code);
	}
}
