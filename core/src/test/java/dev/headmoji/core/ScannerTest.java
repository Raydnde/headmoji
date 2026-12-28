package dev.headmoji.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class ScannerTest {
	private static final Map<String, Emoji> EMOJIS = Map.of("smile", emoji("smile"), "a", emoji("a"));

	private static Emoji emoji(String code) {
		return new Emoji(code, "test", Glyph.parse("item/diamond", true));
	}

	private static String show(List<Scanner.Piece> pieces) {
		return pieces == null ? null : pieces.stream().map(p -> p.emoji() == null ? p.text() : "[" + p.emoji().code() + "]").collect(Collectors.joining("|"));
	}

	private static String typed(String text) {
		return show(Scanner.typed(text, EMOJIS::get));
	}

	@Test
	void codes() {
		assertEquals("hi |[smile]| you", typed("hi :smile: you"));
		assertEquals("[smile]|[a]", typed(":SMILE::a:"));
		assertNull(typed("no emoji"));
		assertNull(typed(":unknown: 12:30:45 http://x:80/"));
	}

	@Test
	void aColonThatOpensNothingDoesNotHideTheNextCode() {
		assertEquals(":b|[smile]", typed(":b:smile:"));
		assertEquals("note:|[smile]", typed("note::smile:"));
	}

	@Test
	void serverTextOnlyKnowsTokens() {
		assertEquals("[smile]| :smile: <emoji:nope>", show(Scanner.tokens("<emoji:smile> :smile: <emoji:nope>", EMOJIS::get)));
		assertNull(Scanner.tokens("<emoji:nope>", EMOJIS::get));
	}

	@Test
	void refusedTokensCannotBeDrawnLater() {
		String out = Scanner.typed("<emoji:vip> x", code -> null).getFirst().text();
		assertFalse(Scanner.hasToken(out));
		assertEquals("<emoji:vip> x", out.replace("\u200c", ""));
	}

	@Test
	void guardBreaksOnlyWhatIsNotAllowed() {
		String fine = "a <emoji:smile> :vip: <emoji";
		assertSame(fine, Scanner.guard(fine, EMOJIS::containsKey));
		String out = Scanner.guard("<emoji:smile> <emoji:<emoji:VIP> <emoji:vip>!", EMOJIS::containsKey);
		assertEquals("<emoji:smile> <\u200cemoji:<\u200cemoji:VIP> <\u200cemoji:vip>!", out);
	}
}
