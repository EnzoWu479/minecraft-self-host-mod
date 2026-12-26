package dev.selfhost.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;

import java.util.List;

/** A list row with its own buttons. */
public abstract class ButtonRow<E extends ButtonRow<E>> extends ContainerObjectSelectionList.Entry<E> {
	protected abstract List<Button> buttons();

	/** Draws the texts and places the buttons, which are drawn right after. */
	protected abstract void draw(Canvas canvas, int x, int y, int width);

	@Override
	public void extractContent(GuiGraphicsExtractor graphics, int mouseX, int mouseY, boolean hovered, float delta) {
		draw(new Canvas(graphics), getContentX(), getContentY(), getContentWidth());
		for (Button button : buttons()) {
			button.extractRenderState(graphics, mouseX, mouseY, delta);
		}
	}

	@Override
	public List<? extends GuiEventListener> children() {
		return buttons();
	}

	@Override
	public List<? extends NarratableEntry> narratables() {
		return buttons();
	}
}
