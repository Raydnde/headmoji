package dev.headmoji.core;

import net.kyori.adventure.text.Component;

/** Whoever runs a command: a player or the console. */
public interface Sender {
	void send(Component message);

	/** Admins are operators or have headmoji.admin. */
	boolean isAdmin();
}
