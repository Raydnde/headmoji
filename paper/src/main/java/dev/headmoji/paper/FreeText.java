package dev.headmoji.paper;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.CommandNode;
import dev.headmoji.core.CommandTree;
import java.lang.reflect.Method;
import org.jspecify.annotations.Nullable;

/** Makes the client ask the server for completions wherever a command takes free text. */
final class FreeText {
	private final Class<?> message = Class.forName("net.minecraft.commands.arguments.MessageArgument");
	/** Since 26.4 the game wraps its arguments and only sends its own kinds of suggestions; null before. */
	private final @Nullable Method unwrap;
	private final @Nullable Class<?> restOfLine;
	private final SuggestionProvider<?> askServer;

	FreeText() throws ReflectiveOperationException {
		Class<?> ask;
		try {
			ask = Class.forName("net.minecraft.commands.suggestions.AskServer");
		} catch (ClassNotFoundException e) {
			unwrap = null;
			restOfLine = null;
			askServer = (context, builder) -> builder.buildFuture();
			return;
		}
		unwrap = Class.forName("net.minecraft.commands.arguments.SerializableArgument$BrigadierWrapper").getMethod("argument");
		restOfLine = Class.forName("net.minecraft.commands.arguments.StringArgument$Greedy");
		askServer = (SuggestionProvider<?>) ask.getMethod("toBrigadier").invoke(ask.getField("INSTANCE").get(null));
	}

	@SuppressWarnings("unchecked")
	<S> void complete(CommandNode<S> root) {
		CommandTree.complete(root, (SuggestionProvider<S>) askServer, this::isText);
	}

	private boolean isText(ArgumentType<?> type) {
		if (unwrap == null || !unwrap.getDeclaringClass().isInstance(type)) return message.isInstance(type) || CommandTree.isRestOfLine(type);
		try {
			Object argument = unwrap.invoke(type);
			return message.isInstance(argument) || restOfLine.isInstance(argument);
		} catch (ReflectiveOperationException e) {
			return false;
		}
	}
}
