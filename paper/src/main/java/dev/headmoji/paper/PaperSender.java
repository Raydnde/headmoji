package dev.headmoji.paper;

import dev.headmoji.core.Sender;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

record PaperSender(CommandSender sender) implements Sender {
	static Sender of(HeadmojiPlugin plugin, CommandSender sender) {
		return sender instanceof Player player ? new PaperUser(plugin, player) : new PaperSender(sender);
	}

	@Override
	public void send(Component message) {
		sender.sendMessage(message);
	}

	@Override
	public boolean isAdmin() {
		return sender.hasPermission("headmoji.admin");
	}
}
