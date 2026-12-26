package dev.selfhost.mc;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.Util;

/** A list row that is selected with a click and chosen with two. */
public abstract class ChoiceRow<E extends ChoiceRow<E>> extends ObjectSelectionList.Entry<E> {
	protected abstract void draw(Canvas canvas, int x, int y, int width);

	protected abstract void onDoubleClick();

	@Override
	public void render(GuiGraphics graphics, int index, int top, int left, int width, int height,
			int mouseX, int mouseY, boolean hovered, float delta) {
		draw(new Canvas(graphics), left, top, width - 4);
	}

	private long lastClick;

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		long now = Util.getMillis();
		if (now - lastClick < 250) {
			onDoubleClick();
		}
		lastClick = now;
		return super.mouseClicked(mouseX, mouseY, button);
	}
}
