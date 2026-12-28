package dev.headmoji.fabric;

import dev.headmoji.core.Brigadier;
import dev.headmoji.core.CommandTree;
import dev.headmoji.core.Sender;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.MessageArgument;
import net.minecraft.server.MinecraftServer;

/** Commands until 26.3: plain Brigadier. */
final class CommandKit implements Brigadier<CommandSourceStack> {
	@Override
	public Sender sender(CommandSourceStack source) {
		return FabricSender.of(source);
	}

	/** Lets every free text argument complete emojis. */
	static void complete(MinecraftServer server) {
		CommandTree.complete(server.getCommands().getDispatcher().getRoot(), (context, builder) -> HeadmojiMod.suggest(context.getSource().getPlayer(), builder),
				type -> type instanceof MessageArgument || CommandTree.isRestOfLine(type));
	}
}
