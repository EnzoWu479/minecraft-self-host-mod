package dev.selfhost;

import java.util.function.BiFunction;

/** Text in the player's language. The game plugs in its own translations; without them, as in tests, the key is returned. */
public final class Lang {
	private static volatile BiFunction<String, Object[], String> translator = (key, args) -> key;

	private Lang() {
	}

	public static void use(BiFunction<String, Object[], String> translator) {
		Lang.translator = translator;
	}

	public static String get(String key, Object... args) {
		return translator.apply(key, args);
	}
}
