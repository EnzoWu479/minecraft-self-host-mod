package dev.selfhost.ui;

import dev.selfhost.Lang;
import dev.selfhost.Services;
import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import dev.selfhost.sync.Progress;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.function.Consumer;

/** Runs slow work on its own thread while showing what is happening, with a way out. */
public class BusyScreen<T> extends ModScreen {
	public interface Work<T> {
		T run(Progress progress) throws IOException, InterruptedException;
	}

	private record State(String text, double fraction) {
	}

	private final Screen parent;
	private final Work<T> work;
	private final Consumer<T> onDone;
	private final Runnable onEnd;
	private volatile State state = new State(Lang.get("selfhostworlds.busy.wait"), -1);
	private volatile boolean finished;
	private volatile T result;
	private volatile Exception error;
	private Thread thread;
	private boolean handled;

	public BusyScreen(Screen parent, String title, Work<T> work, Consumer<T> onDone) {
		this(parent, title, work, onDone, () -> { });
	}

	/** @param onEnd always runs on the client thread when the work stops, whatever the outcome */
	public BusyScreen(Screen parent, String title, Work<T> work, Consumer<T> onDone, Runnable onEnd) {
		super(Component.literal(title));
		this.parent = parent;
		this.work = work;
		this.onDone = onDone;
		this.onEnd = onEnd;
	}

	public static void showError(Screen parent, Exception error) {
		Services.LOGGER.warn("Operation failed", error);
		String text = error instanceof IOException && error.getMessage() != null && error.getMessage().contains(" ")
				? error.getMessage() : Lang.get("selfhostworlds.error.unexpected", error.getClass().getSimpleName());
		Minecraft mc = Minecraft.getInstance();
		Game.show(new AlertScreen(() -> Game.show(parent), Component.literal("Self-Host Worlds"), Component.literal(text)));
	}

	@Override
	protected void init() {
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> {
			b.active = false;
			state = new State(Lang.get("selfhostworlds.busy.cancelling"), -1);
			thread.interrupt();
		}).bounds(width / 2 - 75, height / 2 + 40, 150, 20).build());

		if (thread == null) { // init also runs on resize
			thread = Thread.ofPlatform().daemon().name("SelfHost work").start(() -> {
				try {
					result = work.run((text, fraction) -> {
						if (!Thread.currentThread().isInterrupted()) {
							state = new State(text, fraction);
						}
					});
				} catch (Exception e) {
					error = e;
				}
				finished = true;
			});
		}
	}

	@Override
	public void tick() {
		if (!finished || handled) {
			return;
		}
		handled = true;
		onEnd.run();
		if (error == null) {
			onDone.accept(result);
		} else if (error instanceof InterruptedException || error instanceof java.io.InterruptedIOException) {
			Game.show(parent);
		} else {
			showError(parent, error);
		}
	}

	@Override
	protected void draw(Canvas canvas) {
		State now = state;
		canvas.centered(title, width / 2, height / 2 - 40, 0xFFFFFFFF);
		canvas.centered(now.text() + (now.fraction() >= 0 ? " " + (int) (now.fraction() * 100) + "%" : ""),
				width / 2, height / 2 - 15, 0xFFAAAAAA);
		if (now.fraction() >= 0) {
			int left = width / 2 - 100;
			canvas.fill(left, height / 2 + 5, left + 200, height / 2 + 10, 0xFF404040);
			canvas.fill(left, height / 2 + 5, left + (int) (200 * Math.min(1, now.fraction())), height / 2 + 10, 0xFF55CC55);
		}
	}

	@Override
	public boolean shouldCloseOnEsc() {
		return false;
	}
}
