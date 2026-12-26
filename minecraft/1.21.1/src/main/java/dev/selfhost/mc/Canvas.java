package dev.selfhost.mc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** Drawing, under the same names in every Minecraft version. */
public record Canvas(GuiGraphics graphics) {
	private static Font font() {
		return Minecraft.getInstance().font;
	}

	public void text(String text, int x, int y, int color) {
		graphics.drawString(font(), text, x, y, color);
	}

	public void text(Component text, int x, int y, int color) {
		graphics.drawString(font(), text, x, y, color);
	}

	public void centered(String text, int x, int y, int color) {
		graphics.drawCenteredString(font(), text, x, y, color);
	}

	public void centered(Component text, int x, int y, int color) {
		graphics.drawCenteredString(font(), text, x, y, color);
	}

	public void fill(int left, int top, int right, int bottom, int color) {
		graphics.fill(left, top, right, bottom, color);
	}
}
