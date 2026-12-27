package dev.selfhost.ui;

import dev.selfhost.mc.ButtonRow;
import dev.selfhost.mc.Canvas;
import dev.selfhost.sync.WorldEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import java.util.stream.Stream;

/** The shared worlds, each with its status and its own buttons. */
class WorldList extends ContainerObjectSelectionList<WorldList.Row> {
	private static final int ROW_HEIGHT = 50;
	private static final int GAP = 4;
	private static final int[] BUTTON_WIDTHS = {54, 100, 64, 64};
	private static final int BUTTONS_TOTAL = 54 + 100 + 64 + 64 + 3 * GAP;

	private static final int MESSAGES_WIDTH = 90;

	record Actions(Consumer<WorldEntry> play, Consumer<WorldEntry> send, Consumer<WorldEntry> invite, Consumer<WorldEntry> remove,
			Consumer<WorldEntry> messages) {
	}

	private final Function<WorldEntry, Component> status;
	private final ToIntFunction<WorldEntry> unread;

	WorldList(Minecraft mc, int width, int height, int y, List<WorldEntry> worlds, Function<WorldEntry, Component> status,
			ToIntFunction<WorldEntry> unread, Actions actions) {
		super(mc, width, height, y, ROW_HEIGHT);
		this.status = status;
		this.unread = unread;
		replaceEntries(worlds.stream().map(w -> new Row(w, actions)).toList());
	}

	@Override
	public int getRowWidth() {
		return Math.min(360, width - 16);
	}

	class Row extends ButtonRow<Row> {
		private final WorldEntry world;
		private final Button send;
		private final Button messages;
		/** Those in the bottom line. */
		private final List<Button> buttons;
		private final List<Button> all;

		Row(WorldEntry world, Actions actions) {
			this.world = world;
			this.send = button("selfhostworlds.list.send", actions.send());
			this.send.setTooltip(Tooltip.create(Component.translatable("selfhostworlds.list.send.tooltip")));
			this.buttons = List.of(button("selfhostworlds.list.play", actions.play()), send,
					button("selfhostworlds.list.invite", actions.invite()), button("selfhostworlds.list.remove", actions.remove()));
			this.messages = button("selfhostworlds.messages.title", actions.messages());
			this.messages.setWidth(MESSAGES_WIDTH);
			this.messages.setHeight(12); // beside the name, above the status, which can be long
			this.all = Stream.concat(Stream.of(messages), buttons.stream()).toList();
		}

		private Button button(String key, Consumer<WorldEntry> action) {
			return Button.builder(Component.translatable(key), b -> action.accept(world)).size(20, 20).build();
		}

		@Override
		protected void draw(Canvas canvas, int contentX, int y, int width) {
			int left = contentX + 2;
			int space = width - 4;
			canvas.text(minecraft.font.plainSubstrByWidth(world.name, space - MESSAGES_WIDTH - GAP), left, y + 2, 0xFFFFFFFF);
			canvas.text(status.apply(world), left, y + 13, 0xFFAAAAAA);

			int count = unread.applyAsInt(world);
			messages.setMessage(count == 0 ? Component.translatable("selfhostworlds.messages.title")
					: Component.translatable("selfhostworlds.messages.count", count).withStyle(ChatFormatting.YELLOW));
			messages.setPosition(left + space - MESSAGES_WIDTH, y);
			send.active = world.dirty;
			int extra = Math.max(0, space - BUTTONS_TOTAL) / buttons.size();
			int x = left;
			for (int i = 0; i < buttons.size(); i++) {
				Button button = buttons.get(i);
				button.setWidth(BUTTON_WIDTHS[i] + extra);
				button.setPosition(x, y + 25);
				x += button.getWidth() + GAP;
			}
		}

		@Override
		protected List<Button> buttons() {
			return all;
		}
	}
}
