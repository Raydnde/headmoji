package dev.headmoji.paper;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;
import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Mark;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.jspecify.annotations.Nullable;

/**
 * Clients mark a signed message as "modified by the server" when its text comes with a changed version, and pictures count as a change.
 * If emojis are all that differs, the message is sent as it was signed, and the picture version takes the place of the message in the
 * line around it. Reading it gives exactly what the player signed. Messages that something else changed keep their mark.
 */
final class SignedChat {
	private static final String CHAT = "net.minecraft.network.chat.";

	private final Headmoji headmoji;
	private final Class<?> packetType = Class.forName("net.minecraft.network.protocol.game.ClientboundPlayerChatPacket");
	private final Method[] parts;
	private final Constructor<?> packet, bound, chatType, decoration;
	private final Method getString, asAdventure, content, maskIsEmpty, line, name, target, decorate, holderValue, holderDirect, chat, narration, key, parameters, style, literal;
	private final Object sender, targetPlace, contentPlace;
	private final Codec<Object> codec;

	/** Null if this version cannot do it: pictures have a readable text since 26.1. */
	static @Nullable SignedChat create(Headmoji headmoji) throws ReflectiveOperationException {
		for (RecordComponent part : Class.forName(CHAT + "contents.ObjectContents").getRecordComponents()) if (part.getName().equals("fallback")) return new SignedChat(headmoji);
		return null;
	}

	@SuppressWarnings("unchecked")
	private SignedChat(Headmoji headmoji) throws ReflectiveOperationException {
		this.headmoji = headmoji;
		Class<?> text = Class.forName(CHAT + "Component"), boundType = Class.forName(CHAT + "ChatType$Bound"), type = Class.forName(CHAT + "ChatType");
		Class<?> decorationType = Class.forName(CHAT + "ChatTypeDecoration"), place = Class.forName(CHAT + "ChatTypeDecoration$Parameter"), holder = Class.forName("net.minecraft.core.Holder");
		RecordComponent[] components = packetType.getRecordComponents();
		parts = new Method[components.length];
		Class<?>[] types = new Class<?>[components.length];
		for (int i = 0; i < parts.length; i++) {
			parts[i] = components[i].getAccessor();
			types[i] = components[i].getType();
		}
		packet = packetType.getConstructor(types);
		bound = boundType.getConstructor(holder, text, Optional.class);
		chatType = type.getConstructor(decorationType, decorationType);
		decoration = decorationType.getConstructor(String.class, List.class, Class.forName(CHAT + "Style"));
		getString = text.getMethod("getString");
		literal = text.getMethod("literal", String.class);
		asAdventure = Class.forName("io.papermc.paper.adventure.PaperAdventure").getMethod("asAdventure", text);
		content = packetType.getMethod("body").getReturnType().getMethod("content");
		maskIsEmpty = packetType.getMethod("filterMask").getReturnType().getMethod("isEmpty");
		line = boundType.getMethod("chatType");
		name = boundType.getMethod("name");
		target = boundType.getMethod("targetName");
		decorate = boundType.getMethod("decorate", text);
		holderValue = holder.getMethod("value");
		holderDirect = holder.getMethod("direct", Object.class);
		chat = type.getMethod("chat");
		narration = type.getMethod("narration");
		key = decorationType.getMethod("translationKey");
		parameters = decorationType.getMethod("parameters");
		style = decorationType.getMethod("style");
		sender = place.getField("SENDER").get(null);
		targetPlace = place.getField("TARGET").get(null);
		contentPlace = place.getField("CONTENT").get(null);
		codec = (Codec<Object>) Class.forName(CHAT + "ComponentSerialization").getField("CODEC").get(null);
	}

	boolean isChat(Object packet) {
		return packet.getClass() == packetType;
	}

	Object draw(Object before) throws ReflectiveOperationException {
		Object[] values = new Object[parts.length];
		Object text = null, body = null, mask = null, around = null;
		boolean signed = false;
		int textAt = 0, aroundAt = 0;
		for (int i = 0; i < parts.length; i++) {
			values[i] = parts[i].invoke(before);
			Object value = values[i] instanceof Optional<?> optional ? optional.orElse(null) : values[i];
			switch (parts[i].getName()) {
				case "signature" -> signed = value != null;
				case "unsignedContent" -> {
					text = value;
					textAt = i;
				}
				case "body" -> body = value;
				case "filterMask" -> mask = value;
				case "chatType" -> {
					around = value;
					aroundAt = i;
				}
				default -> {
				}
			}
		}
		if (!signed || text == null || !(boolean) maskIsEmpty.invoke(mask) || !Mark.mayNeedDrawing((String) getString.invoke(text))) return before;
		Component plain = (Component) asAdventure.invoke(null, text), drawn = Text.draw(plain, headmoji);
		String written = (String) content.invoke(body);
		if (drawn == plain || !read(decorate.invoke(around, text)).contains(written) || hasFont(plain)) return before;
		Object kind = holderValue.invoke(line.invoke(around)), chatLine = chat.invoke(kind), narrated = narration.invoke(kind);
		// The line has three places: sender, target and content. The picture version goes where this kind of message has nothing.
		List<?> places = (List<?>) parameters.invoke(chatLine);
		boolean toTarget = !places.contains(targetPlace);
		if (!toTarget && places.contains(sender)) return before;
		List<Object> changed = new ArrayList<>(places);
		changed.replaceAll(p -> p == contentPlace ? toTarget ? targetPlace : sender : p);
		Object instead = decoration.newInstance(key.invoke(chatLine), changed, style.invoke(chatLine));
		boolean keepNarration = toTarget && !((List<?>) parameters.invoke(narrated)).contains(targetPlace);
		Object pictures = vanilla(drawn);
		Object now = bound.newInstance(holderDirect.invoke(null, chatType.newInstance(instead, keepNarration ? narrated : instead)),
				toTarget ? name.invoke(around) : pictures, toTarget ? Optional.of(pictures) : target.invoke(around));
		if (!read(decorate.invoke(now, literal.invoke(null, written))).contains(written)) return before;
		values[textAt] = parts[textAt].getReturnType() == Optional.class ? Optional.empty() : null;
		values[aroundAt] = now;
		return packet.newInstance(values);
	}

	private String read(Object text) throws ReflectiveOperationException {
		return (String) getString.invoke(text);
	}

	/** With the code as what to read instead of a picture, which the text library of older versions does not know. */
	private Object vanilla(Component text) throws ReflectiveOperationException {
		JsonElement json = GsonComponentSerializer.gson().serializeToTree(text);
		addFallback(json);
		return codec.parse(ops(), json).getOrThrow();
	}

	@SuppressWarnings("unchecked")
	private static DynamicOps<JsonElement> ops() throws ReflectiveOperationException {
		Class<?> server = Class.forName("net.minecraft.server.MinecraftServer");
		Object running = server.getMethod("getServer").invoke(null);
		if (running == null) return JsonOps.INSTANCE;
		Object registries = server.getMethod("registryAccess").invoke(running);
		return (DynamicOps<JsonElement>) Class.forName("net.minecraft.core.HolderLookup$Provider").getMethod("createSerializationContext", DynamicOps.class).invoke(registries, JsonOps.INSTANCE);
	}

	private static void addFallback(JsonElement json) {
		if (json.isJsonArray()) json.getAsJsonArray().forEach(SignedChat::addFallback);
		if (!(json instanceof JsonObject object)) return;
		if ((object.has("player") || object.has("sprite")) && object.has("insertion") && !object.has("fallback")) object.add("fallback", object.get("insertion"));
		if (object.has("extra")) addFallback(object.get("extra"));
		if (object.has("with")) addFallback(object.get("with"));
	}

	/** The other thing clients count as a change. */
	private static boolean hasFont(Component text) {
		return text.font() != null || text.children().stream().anyMatch(SignedChat::hasFont);
	}
}
