package dev.headmoji.fabric;

import dev.headmoji.fabric.mixin.TextDisplayInvoker;
import java.util.Iterator;
import java.util.List;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;

/** Shows clients an invisible text display for a moment. It exists in packets only, never in the world. */
final class Preload {
	private static final int SHOWN_TICKS = 40;
	/** Below what the game draws at all, but not 0 to 3, which mean fully visible. */
	private static final byte INVISIBLE = 8;

	/** @param entity 0 until it is shown */
	private record Task(UUID player, Component text, int entity, int[] ticksLeft) {
	}

	private static final Queue<Task> TASKS = new ConcurrentLinkedQueue<>();

	private Preload() {
	}

	static void show(ServerPlayer player, Component text, int delay) {
		TASKS.add(new Task(player.getUUID(), text, 0, new int[] {delay}));
	}

	static void forget() {
		TASKS.clear();
	}

	static void tick(MinecraftServer server) {
		for (Iterator<Task> tasks = TASKS.iterator(); tasks.hasNext(); ) {
			Task task = tasks.next();
			if (task.ticksLeft[0]-- > 0) continue;
			tasks.remove();
			ServerPlayer player = server.getPlayerList().getPlayer(task.player);
			if (player == null) continue;
			if (task.entity != 0) player.connection.send(new ClientboundRemoveEntitiesPacket(task.entity));
			else TASKS.add(new Task(task.player, task.text, spawn(player, task.text), new int[] {SHOWN_TICKS}));
		}
	}

	private static int spawn(ServerPlayer player, Component text) {
		var type = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.withDefaultNamespace("text_display"));
		Display.TextDisplay display = new Display.TextDisplay(type, player.level());
		TextDisplayInvoker set = (TextDisplayInvoker) display;
		set.headmoji$text(text);
		set.headmoji$opacity(INVISIBLE);
		set.headmoji$background(0);
		player.connection.send(new ClientboundAddEntityPacket(display.getId(), display.getUUID(), player.getX(), player.getY(), player.getZ(), 0, 0, type, 0, Vec3.ZERO, 0));
		var data = display.getEntityData().getNonDefaultValues();
		player.connection.send(new ClientboundSetEntityDataPacket(display.getId(), data == null ? List.of() : data));
		return display.getId();
	}
}
