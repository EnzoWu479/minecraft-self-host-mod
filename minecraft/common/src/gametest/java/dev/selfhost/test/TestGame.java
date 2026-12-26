package dev.selfhost.test;

import net.minecraft.client.Minecraft;

import java.util.function.Consumer;
import java.util.function.Function;

/** Drives a running game from the test thread. */
interface TestGame {
	/** Creates a singleplayer world, runs the body inside it and goes back to the title screen. */
	void inNewWorld(Runnable body);

	/** Leaves the current world the way the pause menu does. */
	void leave(Minecraft mc);

	void screenshot(String name);

	/** Clicks at a position of the current screen, in GUI coordinates. */
	void click(double x, double y);

	void waitTicks(int ticks);

	/** Reads something on the client thread; may run more than once. */
	<T> T get(Function<Minecraft, T> question);

	/** Runs on the client thread soon, without waiting for it. */
	void run(Consumer<Minecraft> action);
}
