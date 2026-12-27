package dev.selfhost.ui;

import dev.selfhost.Lang;
import dev.selfhost.Services;
import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import dev.selfhost.sync.Mailbox;
import dev.selfhost.sync.Message;
import dev.selfhost.sync.WorldEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.io.IOException;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;

/** The messages this player exchanged in one world. */
public class MessagesScreen extends ModScreen {
	private final Screen parent;
	private final WorldEntry world;
	private final Mailbox mailbox;
	private final List<Message> messages;
	private final List<String> players;
	private ChoiceList<Message> list;
	private Button read;

	private MessagesScreen(Screen parent, WorldEntry world, Mailbox mailbox, Mailbox.Contents contents) {
		super(Component.translatable("selfhostworlds.messages.of", world.name));
		this.parent = parent;
		this.world = world;
		this.mailbox = mailbox;
		this.messages = new ArrayList<>(contents.messages());
		this.players = contents.players();
	}

	/** Loads the messages, then shows them. */
	public static void open(Screen parent, WorldEntry world) {
		Game.show(new BusyScreen<>(parent, Lang.get("selfhostworlds.messages.of", world.name), progress -> {
			Mailbox mailbox = Services.mailbox(world);
			return new MessagesScreen(parent, world, mailbox, mailbox.open(world));
		}, Game::show));
	}

	@Override
	protected void init() {
		int y = height - 28;
		int left = width / 2 - 152;
		read = Button.builder(Component.translatable("selfhostworlds.messages.read"), b -> read(list.selected())).bounds(left + 102, y, 100, 20).build();
		list = addRenderableWidget(new ChoiceList<>(minecraft, width, height - 72, 36, this::people, this::summary,
				() -> read.active = list != null && list.selected() != null, this::read));
		addRenderableWidget(Button.builder(Component.translatable("selfhostworlds.messages.write"), b -> write("")).bounds(left, y, 98, 20).build());
		addRenderableWidget(read);
		addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose()).bounds(left + 206, y, 98, 20).build());
		list.setItems(messages);
	}

	private String people(Message message) {
		return mailbox.isForMe(message) ? Lang.get("selfhostworlds.messages.from", message.from())
				: Lang.get("selfhostworlds.messages.to", message.to());
	}

	private Component summary(Message message) {
		String line = font.plainSubstrByWidth(date(message) + " · " + message.text(), list.getRowWidth() - 90);
		MutableComponent text = Component.literal(line);
		if (message.read()) {
			return text;
		}
		return mailbox.isForMe(message)
				? Component.translatable("selfhostworlds.messages.unread").withStyle(ChatFormatting.YELLOW).append(" · ").append(text)
				: Component.translatable("selfhostworlds.messages.not_seen").withStyle(ChatFormatting.DARK_GRAY).append(" · ").append(text);
	}

	private static String date(Message message) {
		return DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault()).format(message.sent());
	}

	private void read(Message message) {
		boolean received = mailbox.isForMe(message);
		if (received && !message.read()) {
			messages.replaceAll(m -> m.id().equals(message.id()) ? m.asRead() : m);
			Thread.ofPlatform().daemon().name("SelfHost read").start(() -> {
				try {
					mailbox.markRead(message);
				} catch (IOException | RuntimeException e) {
					Services.LOGGER.warn("Could not mark a message as read", e); // it shows up as new again
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			});
		}
		Game.show(new MessageScreen(this, people(message) + " · " + date(message), message.text(),
				received ? () -> write(message.from()) : null, () -> delete(message)));
	}

	private void write(String to) {
		String help = players.isEmpty() ? Lang.get("selfhostworlds.messages.help")
				: Lang.get("selfhostworlds.messages.help") + "\n\n" + Lang.get("selfhostworlds.messages.players", String.join(", ", players));
		Game.show(new FormScreen(this, Lang.get("selfhostworlds.messages.write"), help,
				List.of(new FormScreen.Field(Lang.get("selfhostworlds.messages.recipient"), to, Mailbox.MAX_NAME),
						new FormScreen.Field(Lang.get("selfhostworlds.messages.text"), "", Mailbox.MAX_TEXT)),
				Lang.get("selfhostworlds.messages.send"), values -> {
			// A failure goes back to the form, so the text is not lost.
			Game.show(new BusyScreen<>(Game.screen(), Lang.get("selfhostworlds.messages.sending"), progress -> {
				mailbox.send(world, values.get(0), values.get(1));
				return null;
			}, done -> open(parent, world)));
		}));
	}

	private void delete(Message message) {
		Game.show(new ConfirmScreen(yes -> {
			if (!yes) {
				Game.show(this);
				return;
			}
			Game.show(new BusyScreen<>(this, Lang.get("selfhostworlds.messages.deleting"), progress -> {
				mailbox.delete(message);
				return null;
			}, done -> open(parent, world)));
		}, Component.translatable("selfhostworlds.messages.delete_title"), Component.translatable("selfhostworlds.messages.delete_text")));
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 14, 0xFFFFFFFF);
		if (messages.isEmpty()) {
			canvas.centered(Component.translatable("selfhostworlds.messages.empty"), width / 2, height / 2 - 4, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
