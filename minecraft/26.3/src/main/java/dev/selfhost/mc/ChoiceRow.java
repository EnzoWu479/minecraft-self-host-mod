package dev.selfhost.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;

/** A list row that is selected with a click and chosen with two. */
public abstract class ChoiceRow<E extends ChoiceRow<E>> extends ObjectSelectionList.Entry<E> {
	protected abstract void draw(Canvas canvas, int x, int y, int width);

	protected abstract void onDoubleClick();

	@Override
	public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float delta) {
		draw(new Canvas(graphics), getContentX(), getContentY(), getContentWidth());
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (doubleClick) {
			onDoubleClick();
		}
		return super.mouseClicked(event, doubleClick);
	}
}
