package dev.selfhost;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/** A missing translation would only show up as a raw key in the middle of the game. */
class LangTest {
	private static final Path MOD = Path.of("../minecraft/common/src/main");
	private static final Pattern KEY = Pattern.compile("\"(selfhostworlds\\.[a-z_.]+)\"");
	private static final Pattern PLACEHOLDER = Pattern.compile("%(\\d+\\$)?s");

	private static JsonObject read(String language) throws IOException {
		return JsonParser.parseString(Files.readString(MOD.resolve("resources/assets/selfhostworlds/lang/" + language + ".json")))
				.getAsJsonObject();
	}

	private static Set<String> keysInCode() throws IOException {
		Set<String> keys = new TreeSet<>();
		for (Path root : List.of(MOD.resolve("java"), Path.of("src/main/java"))) {
			try (var files = Files.walk(root)) {
				for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
					KEY.matcher(Files.readString(file)).results().forEach(m -> keys.add(m.group(1)));
				}
			}
		}
		return keys;
	}

	@Test
	void everyTextExistsInBothLanguages() throws IOException {
		Set<String> used = keysInCode();
		assertEquals(used, new TreeSet<>(read("en_us").keySet()));
		assertEquals(used, new TreeSet<>(read("pt_br").keySet()));
	}

	@Test
	void translationsUseTheSamePlaceholders() throws IOException {
		JsonObject english = read("en_us");
		JsonObject portuguese = read("pt_br");
		for (String key : english.keySet()) {
			assertEquals(placeholders(english, key), placeholders(portuguese, key), key);
		}
	}

	private static Set<String> placeholders(JsonObject texts, String key) {
		String text = texts.get(key).getAsString();
		assertFalse(PLACEHOLDER.matcher(text).replaceAll("").contains("%"), "Minecraft only accepts %s and %1$s: " + key);
		Set<String> found = new TreeSet<>(PLACEHOLDER.matcher(text).results().map(MatchResult::group).toList());
		found.add("count " + PLACEHOLDER.matcher(text).results().filter(m -> m.group(1) == null).count());
		return found;
	}
}
