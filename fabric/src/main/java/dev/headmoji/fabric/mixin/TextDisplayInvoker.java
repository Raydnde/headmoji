package dev.headmoji.fabric.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Display.TextDisplay.class)
public interface TextDisplayInvoker {
	@Invoker("setText")
	void headmoji$text(Component text);

	@Invoker("setTextOpacity")
	void headmoji$opacity(byte opacity);

	@Invoker("setBackgroundColor")
	void headmoji$background(int color);
}
