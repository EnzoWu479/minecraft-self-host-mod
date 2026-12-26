package dev.selfhost.ui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.function.Function;

/** Two-line rows; double-click chooses. */
class ChoiceList<T> extends ObjectSelectionList<ChoiceList<T>.Row> {
	private final Function<T, String> name;
	private final Function<T, Component> detail;
	private final Runnable onSelect;
	private final Consumer<T> onChoose;

	ChoiceList(Minecraft mc, int width, int height, int y, Function<T, String> name, Function<T, Component> detail,
			Runnable onSelect, Consumer<T> onChoose) {
		super(mc, width, height, y, 28);
		this.name = name;
		this.detail = detail;
		this.onSelect = onSelect;
		this.onChoose = onChoose;
	}

	void setItems(List<T> items) {
		T before = selected();
		replaceEntries(items.stream().map(Row::new).toList());
		children().stream().filter(r -> Objects.equals(r.item, before)).findFirst()
				.or(() -> children().stream().findFirst()).ifPresentOrElse(this::setSelected, () -> setSelected(null));
	}

	T selected() {
		Row row = getSelected();
		return row == null ? null : row.item;
	}

	@Override
	public void setSelected(Row row) {
		super.setSelected(row);
		onSelect.run();
	}

	@Override
	public int getRowWidth() {
		return Math.min(320, width - 30);
	}

	class Row extends ObjectSelectionList.Entry<Row> {
		private final T item;

		Row(T item) {
			this.item = item;
		}

		@Override
		public Component getNarration() {
			return Component.literal(name.apply(item));
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
			graphics.text(minecraft.font, name.apply(item), getContentX() + 3, getContentY() + 2, 0xFFFFFFFF);
			graphics.text(minecraft.font, detail.apply(item), getContentX() + 3, getContentY() + 13, 0xFFAAAAAA);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			if (doubleClick) {
				onChoose.accept(item);
			}
			return super.mouseClicked(event, doubleClick);
		}
	}
}
