package dev.headmoji.core;

import java.util.Collection;
import java.util.UUID;
import net.kyori.adventure.text.Component;

/** A player who is online. */
public interface User extends Sender {
	UUID id();

	String name();

	/** @param fallback the answer when no permission plugin says anything */
	boolean has(String permission, boolean fallback);

	/** False if this player must not know that the other one is online, because they are vanished. */
	boolean sees(User other);

	void open(Menu menu);

	void closeMenu();

	/** Sends a message as if the player had typed it. */
	void chat(String message);

	void sound(Sound sound);

	/** Changes what the client completes in chat, on top of player names. */
	void completions(Collection<String> remove, Collection<String> add);

	/** Shows a text to the client for a moment without the player seeing it. */
	void preload(Component text, int delayTicks);

	enum Sound {
		CLICK, DONE, NO
	}
}
