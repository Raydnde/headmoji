package dev.headmoji.fabric;

import dev.headmoji.core.Menu;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;

final class MenuScreen extends MenuBase {
	MenuScreen(int id, Inventory inventory, Menu menu) {
		super(id, inventory, menu);
	}

	@Override
	public void clicked(int slot, int button, ContainerInput type, Player player) {
		Menu.Click click = type == ContainerInput.QUICK_MOVE ? Menu.Click.SHIFT : type != ContainerInput.PICKUP ? null : button == 0 ? Menu.Click.LEFT : Menu.Click.RIGHT;
		boolean movesIntoMenu = type == ContainerInput.QUICK_MOVE || type == ContainerInput.PICKUP_ALL || type == ContainerInput.QUICK_CRAFT;
		if (!handle(slot, click, movesIntoMenu, player)) super.clicked(slot, button, type, player);
	}
}
