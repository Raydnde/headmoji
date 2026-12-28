package dev.headmoji.core;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import java.util.function.Predicate;

/** The parts of a command that must be made another way on some platforms. */
public interface Brigadier<S> {
	interface Suggester {
		void suggest(CommandContext<?> context, SuggestionsBuilder builder);
	}

	Sender sender(S source);

	default ArgumentType<String> word() {
		return StringArgumentType.word();
	}

	/** The rest of the line. */
	default ArgumentType<String> text() {
		return StringArgumentType.greedyString();
	}

	default ArgumentType<Boolean> bool() {
		return BoolArgumentType.bool();
	}

	default SuggestionProvider<S> suggests(Suggester suggester) {
		return (context, builder) -> {
			suggester.suggest(context, builder);
			return builder.buildFuture();
		};
	}

	default Predicate<S> requires(Predicate<Sender> test) {
		return source -> test.test(sender(source));
	}
}
