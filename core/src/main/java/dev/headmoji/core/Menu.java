package dev.headmoji.core;

import java.util.List;
import net.kyori.adventure.text.Component;
import org.jspecify.annotations.Nullable;

/** A chest menu of six rows. */
public final class Menu {
	public static final int SIZE = 54, PAGE = 45;

	public enum Click {
		LEFT, RIGHT, SHIFT
	}

	/** @param item   the id of the item to show, null to show the glyph as a head */
	public record Icon(@Nullable String item, @Nullable Glyph glyph, Component name, List<Component> lore, boolean glow) {
	}

	public interface Handler {
		/** @param held the texture or item id of the stack on the cursor, null if there is none */
		void click(Click click, @Nullable String held);
	}

	public final Component title;
	private final Icon[] icons = new Icon[SIZE];
	private final Handler[] handlers = new Handler[SIZE];

	Menu(Component title) {
		this.title = title;
	}

	void set(int slot, Icon icon, @Nullable Handler handler) {
		icons[slot] = icon;
		handlers[slot] = handler;
	}

	public @Nullable Icon icon(int slot) {
		return icons[slot];
	}

	public void click(int slot, Click click, @Nullable String held) {
		if (slot >= 0 && slot < SIZE && handlers[slot] != null) handlers[slot].click(click, held);
	}
}
