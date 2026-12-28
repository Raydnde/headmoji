package dev.headmoji.paper;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import com.google.common.collect.ImmutableMultimap;
import dev.headmoji.core.Glyph;
import dev.headmoji.core.Menu;
import dev.headmoji.core.User;
import java.util.Collection;
import java.util.UUID;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryHolder;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.SkullMeta;
import org.jspecify.annotations.Nullable;

record PaperUser(HeadmojiPlugin plugin, Player player) implements User {
	private static final UUID HEAD = UUID.nameUUIDFromBytes("headmoji".getBytes(java.nio.charset.StandardCharsets.UTF_8));

	/** Marks our inventories. */
	static final class Holder implements InventoryHolder {
		private final Menu menu;
		private final Inventory inventory;

		Holder(Menu menu) {
			this.menu = menu;
			inventory = Bukkit.createInventory(this, Menu.SIZE, menu.title);
			for (int i = 0; i < Menu.SIZE; i++) if (menu.icon(i) != null) inventory.setItem(i, item(menu.icon(i)));
		}

		Menu menu() {
			return menu;
		}

		@Override
		public Inventory getInventory() {
			return inventory;
		}
	}

	private static ItemStack item(Menu.Icon icon) {
		Material material = icon.item() == null ? Material.PLAYER_HEAD : Material.matchMaterial(icon.item());
		if (material == null || !material.isItem() || material.isAir()) material = Material.NAME_TAG;
		ItemStack stack = ItemStack.of(material);
		stack.editMeta(meta -> {
			meta.displayName(icon.name());
			meta.lore(icon.lore());
			meta.setAttributeModifiers(ImmutableMultimap.of());
			if (icon.glow()) meta.setEnchantmentGlintOverride(true);
			if (meta instanceof SkullMeta skull && icon.glyph() instanceof Glyph.Head head) {
				PlayerProfile profile = Bukkit.createProfile(HEAD, "headmoji");
				profile.setProperty(new ProfileProperty("textures", head.textures()));
				skull.setPlayerProfile(profile);
			}
		});
		// No lines of the item itself: the song of a disc, the effects of a potion.
		stack.unsetData(DataComponentTypes.JUKEBOX_PLAYABLE);
		stack.unsetData(DataComponentTypes.POTION_CONTENTS);
		return stack;
	}

	/** What makes this stack a pack's icon: its texture if it is a head, else its item id. */
	static @Nullable String describe(@Nullable ItemStack stack) {
		if (stack == null || stack.isEmpty()) return null;
		if (stack.getItemMeta() instanceof SkullMeta skull && skull.getPlayerProfile() != null) {
			for (ProfileProperty property : skull.getPlayerProfile().getProperties()) {
				if (property.getName().equals("textures") && Glyph.parse(property.getValue(), true) instanceof Glyph.Head head) return head.hash();
			}
		}
		return stack.getType().getKey().getKey();
	}

	@Override
	public UUID id() {
		return player.getUniqueId();
	}

	@Override
	public String name() {
		return player.getName();
	}

	@Override
	public void send(Component message) {
		player.sendMessage(message);
	}

	@Override
	public boolean isAdmin() {
		return player.hasPermission("headmoji.admin");
	}

	@Override
	public boolean has(String permission, boolean fallback) {
		return player.isPermissionSet(permission) ? player.hasPermission(permission) : fallback;
	}

	@Override
	public boolean sees(User other) {
		return player.canSee(((PaperUser) other).player);
	}

	@Override
	public void open(Menu menu) {
		player.openInventory(new Holder(menu).getInventory());
	}

	@Override
	public void closeMenu() {
		player.closeInventory();
	}

	@Override
	public void chat(String message) {
		player.chat(message);
	}

	@Override
	public void sound(Sound sound) {
		String key = switch (sound) {
			case CLICK -> "ui.button.click";
			case DONE -> "entity.experience_orb.pickup";
			case NO -> "block.note_block.bass";
		};
		player.playSound(net.kyori.adventure.sound.Sound.sound(Key.key(key), net.kyori.adventure.sound.Sound.Source.MASTER, 0.3f, 1f));
	}

	/** A text display only this player gets, for two seconds. */
	@Override
	public void preload(Component text, int delayTicks) {
		player.getScheduler().runDelayed(plugin, task -> {
			TextDisplay display = player.getWorld().spawn(player.getLocation(), TextDisplay.class, it -> {
				it.setVisibleByDefault(false);
				it.setPersistent(false);
				it.text(text);
				// Below what the game draws at all, but not 0 to 3, which mean fully visible.
				it.setTextOpacity((byte) 8);
				it.setBackgroundColor(Color.fromARGB(0));
			});
			player.showEntity(plugin, display);
			display.getScheduler().runDelayed(plugin, done -> display.remove(), null, 40);
		}, null, Math.max(1, delayTicks));
	}

	@Override
	public void completions(Collection<String> remove, Collection<String> add) {
		if (!remove.isEmpty()) player.removeCustomChatCompletions(remove);
		if (!add.isEmpty()) player.addCustomChatCompletions(add);
	}
}
