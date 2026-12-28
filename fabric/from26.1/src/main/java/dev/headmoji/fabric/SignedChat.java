package dev.headmoji.fabric;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.ChatTypeDecoration;
import net.minecraft.network.chat.ChatTypeDecoration.Parameter;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;

/**
 * Clients mark a signed message as "modified by the server" when its text comes with a changed version, and pictures count as a change.
 * If emojis are all that differs, the message is sent as it was signed, and the picture version takes the place of the message in the
 * line around it. Reading it gives exactly what the player signed. Messages that something else changed keep their mark.
 */
public final class SignedChat {
	private SignedChat() {
	}

	public static ClientboundPlayerChatPacket draw(ClientboundPlayerChatPacket packet) {
		Component text = ChatPacket.changedText(packet);
		if (text == null || !ChatPacket.isSigned(packet) || !packet.filterMask().isEmpty()) return packet;
		Component drawn = Text.draw(text);
		ChatType.Bound line = packet.chatType();
		String signed = packet.body().content();
		if (drawn == text || !line.decorate(text).getString().contains(signed) || hasFont(text)) return packet;
		ChatTypeDecoration chat = line.chatType().value().chat(), narration = line.chatType().value().narration();
		// The line has three places: sender, target and content. The picture version goes where this kind of message has nothing.
		boolean target = !chat.parameters().contains(Parameter.TARGET);
		if (!target && chat.parameters().contains(Parameter.SENDER)) return packet;
		ChatTypeDecoration instead = with(chat, target ? Parameter.TARGET : Parameter.SENDER);
		ChatType.Bound changed = new ChatType.Bound(Holder.direct(new ChatType(instead, target && !narration.parameters().contains(Parameter.TARGET) ? narration : instead)),
				target ? line.name() : drawn, target ? Optional.of(drawn) : line.targetName());
		return changed.decorate(Component.literal(signed)).getString().contains(signed) ? ChatPacket.asSigned(packet, changed) : packet;
	}

	private static ChatTypeDecoration with(ChatTypeDecoration decoration, Parameter content) {
		List<Parameter> parameters = new ArrayList<>(decoration.parameters());
		parameters.replaceAll(parameter -> parameter == Parameter.CONTENT ? content : parameter);
		return new ChatTypeDecoration(decoration.translationKey(), parameters, decoration.style());
	}

	/** The other thing clients count as a change. */
	private static boolean hasFont(Component text) {
		if (!text.getStyle().getFont().equals(FontDescription.DEFAULT) || text.getSiblings().stream().anyMatch(SignedChat::hasFont)) return true;
		if (!(text.getContents() instanceof TranslatableContents translatable)) return false;
		for (Object argument : translatable.getArgs()) if (argument instanceof Component part && hasFont(part)) return true;
		return false;
	}
}
