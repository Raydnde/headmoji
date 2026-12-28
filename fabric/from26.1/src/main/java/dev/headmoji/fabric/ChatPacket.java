package dev.headmoji.fabric;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.Optional;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import org.jspecify.annotations.Nullable;

/** The parts of the chat packet that may be missing: null until 26.2, an Optional since 26.3. One jar runs on both. */
final class ChatPacket {
	private static final RecordComponent[] PARTS = ClientboundPlayerChatPacket.class.getRecordComponents();
	private static final Constructor<ClientboundPlayerChatPacket> NEW;
	private static final Method SIGNATURE, TEXT;

	static {
		Class<?>[] types = new Class<?>[PARTS.length];
		for (int i = 0; i < types.length; i++) types[i] = PARTS[i].getType();
		try {
			NEW = ClientboundPlayerChatPacket.class.getConstructor(types);
			SIGNATURE = ClientboundPlayerChatPacket.class.getMethod("signature");
			TEXT = ClientboundPlayerChatPacket.class.getMethod("unsignedContent");
		} catch (ReflectiveOperationException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private ChatPacket() {
	}

	static boolean isSigned(ClientboundPlayerChatPacket packet) {
		return get(SIGNATURE, packet) != null;
	}

	/** What the server made of the message, null if nothing. */
	static @Nullable Component changedText(ClientboundPlayerChatPacket packet) {
		return (Component) get(TEXT, packet);
	}

	static ClientboundPlayerChatPacket asSigned(ClientboundPlayerChatPacket packet, ChatType.Bound line) {
		try {
			Object[] values = new Object[PARTS.length];
			for (int i = 0; i < values.length; i++) {
				values[i] = switch (PARTS[i].getName()) {
					case "unsignedContent" -> PARTS[i].getType() == Optional.class ? Optional.empty() : null;
					case "chatType" -> line;
					default -> PARTS[i].getAccessor().invoke(packet);
				};
			}
			return NEW.newInstance(values);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static @Nullable Object get(Method part, ClientboundPlayerChatPacket packet) {
		try {
			Object value = part.invoke(packet);
			return value instanceof Optional<?> optional ? optional.orElse(null) : value;
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}
}
