package dev.headmoji.core;

import java.nio.file.Path;
import java.util.Collection;
import org.jspecify.annotations.Nullable;

/** What Paper and Fabric do differently. */
public interface Platform {
	/** The folder of config.yml. */
	Path folder();

	String version();

	Collection<? extends User> online();

	/** The head of a player who is online, by name ignoring case. */
	Glyph.@Nullable Player head(String name);

	/** Runs on the thread the player belongs to, or not at all if the player left. */
	void run(User user, Runnable task);

	void async(Runnable task);

	void info(String message);

	void warn(String message);
}
