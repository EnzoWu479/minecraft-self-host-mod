package dev.selfhost.sync;

import com.google.gson.Gson;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Everything a friend needs to reach the world, except access itself: their e-mail must also be invited. */
public final class InviteCode {
	private static final String PREFIX = "SHW1-";

	private record Content(String folder, String name, String id, String secret) {
	}

	private InviteCode() {
	}

	public static String encode(WorldEntry entry) {
		String json = new Gson().toJson(new Content(entry.folderId, entry.name, entry.clientId, entry.clientSecret));
		return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
	}

	/** Returns null when the text is not a valid code. */
	public static WorldEntry decode(String code) {
		String text = code.strip();
		if (!text.startsWith(PREFIX)) {
			return null;
		}
		try {
			Content content = new Gson().fromJson(new String(
					Base64.getUrlDecoder().decode(text.substring(PREFIX.length())), StandardCharsets.UTF_8), Content.class);
			// The folder id becomes a local folder name and part of a Drive query, so accept only Drive's own alphabet.
			if (content == null || content.folder() == null || !content.folder().matches("[A-Za-z0-9_-]{10,100}")
					|| content.name() == null || content.id() == null || content.secret() == null) {
				return null;
			}
			WorldEntry entry = new WorldEntry();
			entry.folderId = content.folder();
			entry.name = content.name();
			entry.clientId = content.id();
			entry.clientSecret = content.secret();
			return entry;
		} catch (RuntimeException e) {
			return null;
		}
	}
}
