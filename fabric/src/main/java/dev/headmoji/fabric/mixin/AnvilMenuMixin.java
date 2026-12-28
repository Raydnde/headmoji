package dev.headmoji.fabric.mixin;

import dev.headmoji.fabric.HeadmojiMod;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.ItemCombinerMenu;
import net.minecraft.world.inventory.ItemCombinerMenuSlotDefinition;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** What is named in an anvil is drawn once it is a mob, an opened chest or in a death message. */
@Mixin(AnvilMenu.class)
abstract class AnvilMenuMixin extends ItemCombinerMenu {
	private AnvilMenuMixin(MenuType<?> type, int id, Inventory inventory, ContainerLevelAccess access, ItemCombinerMenuSlotDefinition slots) {
		super(type, id, inventory, access, slots);
	}

	@Inject(method = "createResult", at = @At("RETURN"))
	private void headmoji$rename(CallbackInfo info) {
		ItemStack result = resultSlots.getItem(0);
		Component name = result.get(DataComponents.CUSTOM_NAME);
		// A name the item already had was given by somebody who may.
		if (name == null || !(player instanceof ServerPlayer renaming) || name.equals(inputSlots.getItem(0).get(DataComponents.CUSTOM_NAME))) return;
		Component now = HeadmojiMod.rename(renaming, name);
		if (now != name) result.set(DataComponents.CUSTOM_NAME, now);
	}
}
