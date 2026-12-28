package dev.headmoji.fabric;

import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import dev.headmoji.core.Glyph;
import dev.headmoji.core.Menu;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import org.jspecify.annotations.Nullable;

/** A menu as a chest nothing can be taken from. The part that differs between game versions is {@code MenuScreen}. */
abstract class MenuBase extends ChestMenu {
	private static final UUID HEAD = UUID.nameUUIDFromBytes("headmoji".getBytes(StandardCharsets.UTF_8));

	private final Menu menu;

	MenuBase(int id, Inventory inventory, Menu menu) {
		super(MenuType.GENERIC_9x6, id, inventory, new SimpleContainer(Menu.SIZE), 6);
		this.menu = menu;
		for (int i = 0; i < Menu.SIZE; i++) if (menu.icon(i) != null) getContainer().setItem(i, item(menu.icon(i)));
	}

	/** @return true if the click was ours and must not move items */
	boolean handle(int slot, Menu.@Nullable Click click, boolean movesIntoMenu, Player player) {
		if (slot < 0 || slot >= Menu.SIZE) return movesIntoMenu;
		if (click != null) {
			String held = describe(getCarried());
			HeadmojiMod.headmoji().run(new FabricUser((net.minecraft.server.level.ServerPlayer) player), () -> menu.click(slot, click, held));
		}
		sendAllDataToRemote();
		return true;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int slot) {
		return ItemStack.EMPTY;
	}

	@Override
	public boolean stillValid(Player player) {
		return true;
	}

	private static ItemStack item(Menu.Icon icon) {
		Identifier id = icon.item() == null ? null : Identifier.tryParse(icon.item());
		ItemStack stack = new ItemStack(icon.item() == null ? Items.PLAYER_HEAD : id == null ? Items.NAME_TAG : BuiltInRegistries.ITEM.getOptional(id).orElse(Items.NAME_TAG));
		if (stack.isEmpty()) stack = new ItemStack(Items.NAME_TAG);
		stack.set(DataComponents.CUSTOM_NAME, Text.vanilla(icon.name()));
		stack.set(DataComponents.LORE, new ItemLore(icon.lore().stream().map(Text::vanilla).toList()));
		// No lines of the item itself: damage, the song of a disc, the effects of a potion.
		stack.set(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
		stack.remove(DataComponents.JUKEBOX_PLAYABLE);
		stack.remove(DataComponents.POTION_CONTENTS);
		if (icon.glow()) stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		if (icon.item() == null && icon.glyph() instanceof Glyph.Head head) {
			var properties = new PropertyMap(ImmutableMultimap.of("textures", new Property("textures", head.textures())));
			stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(new GameProfile(HEAD, "headmoji", properties)));
		}
		return stack;
	}

	/** What makes this stack a pack's icon: its texture if it is a head, else its item id. */
	private static @Nullable String describe(ItemStack stack) {
		if (stack.isEmpty()) return null;
		ResolvableProfile profile = stack.get(DataComponents.PROFILE);
		if (profile != null) {
			for (Property property : profile.partialProfile().properties().get("textures")) {
				if (Glyph.parse(property.value(), true) instanceof Glyph.Head head) return head.hash();
			}
		}
		Identifier item = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return item.getNamespace().equals(Identifier.DEFAULT_NAMESPACE) ? item.getPath() : item.toString();
	}
}
