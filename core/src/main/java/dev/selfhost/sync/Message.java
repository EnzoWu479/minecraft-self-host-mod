package dev.selfhost.sync;

import java.time.Instant;

/** A message left in a world by one player for another. */
public record Message(String id, String from, String to, String text, Instant sent, boolean read) {
	public Message asRead() {
		return new Message(id, from, to, text, sent, true);
	}
}
