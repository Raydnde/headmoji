package dev.headmoji.core;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import java.lang.reflect.Field;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.function.Predicate;

/** Gives the free text arguments of commands (/msg, /me, /say, /tell...) emoji completion. */
public final class CommandTree {
	private static final Field SUGGESTIONS;

	static {
		try {
			SUGGESTIONS = ArgumentCommandNode.class.getDeclaredField("customSuggestions");
			SUGGESTIONS.setAccessible(true);
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private CommandTree() {
	}

	/**
	 * Sets the provider on every argument that takes free text and completes nothing so far.
	 *
	 * @param isText whether an argument is a message or the rest of the line
	 */
	public static <S> void complete(CommandNode<S> root, SuggestionProvider<S> provider, Predicate<ArgumentType<?>> isText) {
		walk(root, provider, isText, Collections.newSetFromMap(new IdentityHashMap<>()));
	}

	/** Whether an argument of Brigadier itself takes the rest of the line. */
	public static boolean isRestOfLine(ArgumentType<?> type) {
		return type instanceof StringArgumentType string && string.getType() == StringArgumentType.StringType.GREEDY_PHRASE;
	}

	private static <S> void walk(CommandNode<S> node, SuggestionProvider<S> provider, Predicate<ArgumentType<?>> isText, Set<CommandNode<S>> seen) {
		if (!seen.add(node)) return;
		if (node instanceof ArgumentCommandNode<?, ?> argument && argument.getCustomSuggestions() == null && isText.test(argument.getType())) {
			try {
				SUGGESTIONS.set(argument, provider);
			} catch (IllegalAccessException e) {
				throw new IllegalStateException(e);
			}
		}
		for (CommandNode<S> child : node.getChildren()) walk(child, provider, isText, seen);
	}
}
