package dev.selfhost;


import dev.selfhost.mc.Game;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;

public class SelfHostClient implements ClientModInitializer {
	private static final int MOVE_UP = 18;
	private static final int MOVE_DOWN = 6;

	@Override
	public void onInitializeClient() {
		Lang.use(I18n::get);
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
			if (screen instanceof TitleScreen) {
				addTitleButton(screen);
			} else if (screen instanceof PauseScreen) {
				Mail.addPauseButton(screen);
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(HostSession::tick);
		ClientTickEvents.END_CLIENT_TICK.register(Mail::tick);
		ServerLifecycleEvents.SERVER_STARTED.register(HostSession::serverStarted);
		ServerLifecycleEvents.SERVER_STOPPED.register(HostSession::serverStopped);
	}

	/** Opens a row below the big menu buttons, moving the others mostly up so the last row still fits in a small window. */
	private static void addTitleButton(Screen screen) {
		List<AbstractWidget> widgets = Game.widgets(screen);
		int bottom = widgets.stream().filter(w -> w.getWidth() == 200).mapToInt(AbstractWidget::getY).max()
				.orElse(screen.height / 4 + 48);
		for (AbstractWidget widget : widgets) {
			if (widget.getY() >= screen.height - 10) {
				continue; // copyright line
			}
			widget.setY(widget.getY() + (widget.getY() > bottom ? MOVE_DOWN : -MOVE_UP));
		}
		widgets.add(Button.builder(Component.literal("Self-Host Worlds"), b -> Services.open(screen))
				.bounds(screen.width / 2 - 100, bottom + MOVE_DOWN, 200, 20).build());
	}
}
