package dev.headmoji.paper;

import dev.headmoji.core.Headmoji;
import dev.headmoji.core.Mark;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

/**
 * Draws {@code <emoji:code>} in everything the server sends: tab list, scoreboard, titles, boss bars, holograms, menu titles, messages.
 * Uses the game's own classes by reflection. Since 1.20.5 Paper runs with Mojang's names, so one jar fits every version.
 */
final class Packets {
	private static final Key KEY = Key.key("headmoji", "packets");
	private static final String GAME = "net.minecraft.network.protocol.game.";
	/** The packets with text that can be the server's own. */
	private static final Set<String> PACKETS = Set.of("ClientboundSystemChatPacket", "ClientboundPlayerChatPacket", "ClientboundDisguisedChatPacket",
			"ClientboundSetActionBarTextPacket", "ClientboundSetTitleTextPacket", "ClientboundSetSubtitleTextPacket", "ClientboundTabListPacket",
			"ClientboundPlayerInfoUpdatePacket", "ClientboundSetObjectivePacket", "ClientboundSetScorePacket", "ClientboundSetPlayerTeamPacket",
			"ClientboundBossEventPacket", "ClientboundOpenScreenPacket", "ClientboundSetEntityDataPacket", "ClientboundBundlePacket");
	/** What those packets keep their text in. */
	private static final Set<String> PARTS = Set.of("net.minecraft.network.chat.ChatType$Bound", "net.minecraft.network.chat.numbers.FixedFormat",
			"net.minecraft.network.syncher.SynchedEntityData$DataValue");

	private final Headmoji headmoji;
	private final Class<?> vanilla;
	private final MethodHandle getString, asAdventure, asVanilla;
	/** Null before 26.1. */
	private final @Nullable SignedChat signedChat;

	private Packets(Headmoji headmoji) throws ReflectiveOperationException {
		this.headmoji = headmoji;
		var lookup = MethodHandles.publicLookup();
		vanilla = Class.forName("net.minecraft.network.chat.Component");
		Class<?> converter = Class.forName("io.papermc.paper.adventure.PaperAdventure");
		getString = lookup.findVirtual(vanilla, "getString", MethodType.methodType(String.class)).asType(MethodType.methodType(String.class, Object.class));
		asAdventure = lookup.findStatic(converter, "asAdventure", MethodType.methodType(Component.class, vanilla)).asType(MethodType.methodType(Component.class, Object.class));
		asVanilla = lookup.findStatic(converter, "asVanilla", MethodType.methodType(vanilla, Component.class)).asType(MethodType.methodType(Object.class, Component.class));
		for (String packet : PACKETS) Class.forName(GAME + packet);
		signedChat = SignedChat.create(headmoji);
	}

	/** Puts a handler into every connection from now on. */
	static void listen(Headmoji headmoji) throws ReflectiveOperationException {
		Packets packets = new Packets(headmoji);
		Class<?> listener = Class.forName("io.papermc.paper.network.ChannelInitializeListener");
		Object ours = Proxy.newProxyInstance(Packets.class.getClassLoader(), new Class<?>[] {listener}, (proxy, method, arguments) -> switch (method.getName()) {
			case "afterInitChannel" -> {
				((Channel) arguments[0]).pipeline().addBefore("packet_handler", "headmoji", packets.new Handler());
				yield null;
			}
			case "equals" -> proxy == arguments[0];
			case "hashCode" -> System.identityHashCode(proxy);
			default -> "Headmoji";
		});
		holder().getMethod("addListener", Key.class, listener).invoke(null, KEY, ours);
	}

	static void stop() {
		try {
			holder().getMethod("removeListener", Key.class).invoke(null, KEY);
		} catch (ReflectiveOperationException e) {
			// Then there was nothing to add either.
		}
	}

	private static Class<?> holder() throws ClassNotFoundException {
		return Class.forName("io.papermc.paper.network.ChannelInitializeListenerHolder");
	}

	private final class Handler extends ChannelDuplexHandler {
		@Override
		public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) throws Exception {
			Object out = packet;
			try {
				if (signedChat != null && signedChat.isChat(packet)) out = signedChat.draw(packet);
				if (shape.get(packet.getClass()).fields.length > 0) out = rewrite(out);
			} catch (Throwable e) {
				headmoji.warnOnce("Could not draw emojis in a " + packet.getClass().getSimpleName() + ": " + e);
			}
			super.write(context, out, promise);
		}
	}

	/** The fields of a class that can hold text, and how to make a changed copy of a record. */
	private record Shape(Field[] fields, Constructor<?> constructor, Field[] components) {
		static final Shape NONE = new Shape(new Field[0], null, null);
	}

	private final ClassValue<Shape> shape = new ClassValue<>() {
		@Override
		protected Shape computeValue(Class<?> type) {
			String name = type.getName();
			boolean packet = name.startsWith(GAME) && (PACKETS.contains(type.getSimpleName()) || type.getNestHost() != type && PACKETS.contains(type.getNestHost().getSimpleName()));
			if (!packet && !PARTS.contains(name)) return Shape.NONE;
			try {
				List<Field> fields = new ArrayList<>();
				for (Class<?> c = type; c != Object.class && c != Record.class; c = c.getSuperclass()) {
					for (Field field : c.getDeclaredFields()) {
						if (Modifier.isStatic(field.getModifiers()) || !mayHoldText(field.getType())) continue;
						field.setAccessible(true);
						fields.add(field);
					}
				}
				if (fields.isEmpty()) return Shape.NONE;
				if (!type.isRecord()) return new Shape(fields.toArray(Field[]::new), null, null);
				RecordComponent[] parts = type.getRecordComponents();
				Class<?>[] types = new Class<?>[parts.length];
				Field[] components = new Field[parts.length];
				for (int i = 0; i < parts.length; i++) {
					types[i] = parts[i].getType();
					components[i] = type.getDeclaredField(parts[i].getName());
					components[i].setAccessible(true);
				}
				Constructor<?> constructor = type.getDeclaredConstructor(types);
				constructor.setAccessible(true);
				return new Shape(fields.toArray(Field[]::new), constructor, components);
			} catch (ReflectiveOperationException e) {
				throw new IllegalStateException(e);
			}
		}
	};

	private boolean mayHoldText(Class<?> type) {
		return type == Object.class || type == Optional.class || Iterable.class.isAssignableFrom(type) || type == vanilla || PARTS.contains(type.getName())
				|| type.getName().equals("net.minecraft.network.chat.numbers.NumberFormat")
				|| type.getName().startsWith(GAME) && type.getNestHost() != type && !type.isEnum();
	}

	/** The same instance comes back if there is no emoji inside. */
	private Object rewrite(Object value) throws Throwable {
		if (value == null || value instanceof String || value instanceof Number) return value;
		if (vanilla.isInstance(value)) {
			if (!Mark.mayNeedDrawing((String) getString.invokeExact(value))) return value;
			Component before = (Component) asAdventure.invokeExact(value), now = Text.draw(before, headmoji);
			return now == before ? value : (Object) asVanilla.invokeExact(now);
		}
		if (value instanceof Optional<?> optional) {
			if (optional.isEmpty()) return value;
			Object now = rewrite(optional.get());
			return now == optional.get() ? value : Optional.of(now);
		}
		if (value instanceof Iterable<?> iterable) {
			List<Object> all = null;
			int i = 0;
			for (Object before : iterable) {
				Object now = rewrite(before);
				if (all == null && now != before) {
					all = new ArrayList<>();
					int copied = 0;
					for (Object o : iterable) if (copied++ < i) all.add(o); else break;
				}
				if (all != null) all.add(now);
				i++;
			}
			return all == null ? value : all;
		}
		Shape shape = this.shape.get(value.getClass());
		if (shape.fields.length == 0) return value;
		if (shape.constructor == null) {
			// Older style packets have no way to be copied. Changing them is fine: everyone gets the same emojis.
			for (Field field : shape.fields) {
				Object before = field.get(value), now = rewrite(before);
				if (now != before) field.set(value, now);
			}
			return value;
		}
		Object[] values = null;
		for (int i = 0; i < shape.components.length; i++) {
			if (!mayHoldText(shape.components[i].getType())) continue;
			Object before = shape.components[i].get(value), now = rewrite(before);
			if (now == before) continue;
			if (values == null) {
				values = new Object[shape.components.length];
				for (int j = 0; j < values.length; j++) values[j] = shape.components[j].get(value);
			}
			values[i] = now;
		}
		return values == null ? value : shape.constructor.newInstance(values);
	}
}
