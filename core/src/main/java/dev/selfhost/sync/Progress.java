package dev.selfhost.sync;

/** Receives what is going on; fraction is 0..1, or negative when unknown. */
@FunctionalInterface
public interface Progress {
	void update(String text, double fraction);
}
