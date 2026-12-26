package dev.selfhost.mc;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public abstract class ModScreen extends Screen {
	protected ModScreen(Component title) {
		super(title);
	}

	/** Draws on top of the background and the widgets. */
	protected abstract void draw(Canvas canvas);

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.render(graphics, mouseX, mouseY, delta);
		draw(new Canvas(graphics));
	}
}
