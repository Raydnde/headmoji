package dev.headmoji.fabric;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.headmoji.core.Brigadier;
import dev.headmoji.core.CommandTree;
import dev.headmoji.core.Sender;
import dev.headmoji.fabric.mixin.CommandBoxAccessor;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.BooleanArgument;
import net.minecraft.commands.arguments.MessageArgument;
import net.minecraft.commands.arguments.SerializableArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Commands since 26.4: the game keeps a second tree for completion, which only takes its own kinds of arguments, suggestions and
 * requirements.
 */
final class CommandKit implements Brigadier<CommandSourceStack> {
	@Override
	public Sender sender(CommandSourceStack source) {
		return FabricSender.of(source);
	}

	@Override
	public ArgumentType<String> word() {
		return StringArgument.word();
	}

	@Override
	public ArgumentType<String> text() {
		return StringArgument.greedyString();
	}

	@Override
	public ArgumentType<Boolean> bool() {
		return BooleanArgument.bool();
	}

	@Override
	public SuggestionProvider<CommandSourceStack> suggests(Suggester suggester) {
		ServerOnlyCustomSuggestion suggestion = (server, context, builder) -> {
			suggester.suggest(context, builder);
			return builder.buildFuture();
		};
		return suggestion.toBrigadier();
	}

	@Override
	public Predicate<CommandSourceStack> requires(Predicate<Sender> test) {
		return PermissionPredicates.custom(context -> {
			CommandSourceStack source = context.get(PermissionContext.COMMAND_SOURCE_STACK);
			return source == null || test.test(sender(source));
		}, true);
	}

	/** Lets every free text argument complete emojis. */
	static void complete(MinecraftServer server) {
		ServerOnlyCustomSuggestion suggestion = (running, context, builder) ->
				HeadmojiMod.suggest(context.getSource().entity() instanceof ServerPlayer player ? player : null, builder);
		SuggestionProvider<SuggestionContext> provider = suggestion.toBrigadier();
		CommandTree.complete(((CommandBoxAccessor<SuggestionContext>) server.getCommands().suggestionBox()).headmoji$dispatcher().getRoot(), provider,
				type -> type instanceof SerializableArgument.BrigadierWrapper<?> wrapper && (wrapper.argument() instanceof MessageArgument || wrapper.argument() instanceof StringArgument.Greedy));
	}
}
