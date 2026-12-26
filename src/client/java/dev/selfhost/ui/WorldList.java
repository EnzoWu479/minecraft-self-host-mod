package dev.selfhost.ui;

import dev.selfhost.sync.WorldEntry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;

/** The shared worlds, each with its status and its own buttons. */
class WorldList extends ContainerObjectSelectionList<WorldList.Row> {
	private static final int ROW_HEIGHT = 50;
	private static final int GAP = 4;
	private static final int[] BUTTON_WIDTHS = {54, 100, 64, 64};
	private static final int BUTTONS_TOTAL = 54 + 100 + 64 + 64 + 3 * GAP;

	record Actions(Consumer<WorldEntry> play, Consumer<WorldEntry> send, Consumer<WorldEntry> invite, Consumer<WorldEntry> remove) {
	}

	private final Function<WorldEntry, Component> status;

	WorldList(Minecraft mc, int width, int height, int y, List<WorldEntry> worlds, Function<WorldEntry, Component> status, Actions actions) {
		super(mc, width, height, y, ROW_HEIGHT);
		this.status = status;
		replaceEntries(worlds.stream().map(w -> new Row(w, actions)).toList());
	}

	@Override
	public int getRowWidth() {
		return Math.min(360, width - 16);
	}

	class Row extends ContainerObjectSelectionList.Entry<Row> {
		private final WorldEntry world;
		private final Button send;
		private final List<Button> buttons;

		Row(WorldEntry world, Actions actions) {
			this.world = world;
			this.send = button("Enviar progresso", actions.send());
			this.send.setTooltip(Tooltip.create(Component.literal("Envia ao Drive o que ficou só neste PC, por exemplo após uma queda.")));
			this.buttons = List.of(button("Jogar", actions.play()), send, button("Convidar", actions.invite()), button("Remover", actions.remove()));
		}

		private Button button(String text, Consumer<WorldEntry> action) {
			return Button.builder(Component.literal(text), b -> action.accept(world)).size(20, 20).build();
		}

		@Override
		public void extractContent(GuiGraphicsExtractor graphics, boolean hovered) {
			int left = getContentX() + 2;
			int space = getContentWidth() - 4;
			graphics.text(minecraft.font, minecraft.font.plainSubstrByWidth(world.name, space), left, getContentY() + 2, 0xFFFFFFFF);
			graphics.text(minecraft.font, status.apply(world), left, getContentY() + 13, 0xFFAAAAAA);

			send.active = world.dirty;
			int extra = Math.max(0, space - BUTTONS_TOTAL) / buttons.size();
			int x = left;
			for (int i = 0; i < buttons.size(); i++) {
				Button button = buttons.get(i);
				button.setWidth(BUTTON_WIDTHS[i] + extra);
				button.setPosition(x, getContentY() + 25);
				button.extractRenderState(graphics);
				x += button.getWidth() + GAP;
			}
		}

		@Override
		public List<? extends GuiEventListener> children() {
			return buttons;
		}

		@Override
		public List<? extends NarratableEntry> narratables() {
			return buttons;
		}
	}
}
