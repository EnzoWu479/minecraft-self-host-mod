package dev.selfhost;

import dev.selfhost.mc.Game;
import dev.selfhost.sync.Message;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.ui.MessagesScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/** Messages while playing: tells about new ones in the chat and adds a button to the pause menu. */
public final class Mail {
	private static final int CHECK_TICKS = 20 * 60;

	/** The shared world this player joined as a guest; the host's is in {@link HostSession}. */
	private static WorldEntry joined;
	private static boolean playing;
	private static int ticks;
	private static final Set<String> ANNOUNCED = new HashSet<>();
	private static volatile boolean checking;

	private Mail() {
	}

	/** Call when connecting to a friend's game, or with null when that did not work out. */
	public static void join(WorldEntry entry) {
		joined = entry;
	}

	private static WorldEntry world() {
		WorldEntry hosted = HostSession.world();
		return hosted != null ? hosted : joined;
	}

	static void addPauseButton(Screen screen) {
		WorldEntry world = world();
		if (world != null) {
			Game.widgets(screen).add(Button.builder(Component.translatable("selfhostworlds.messages.title"),
					b -> MessagesScreen.open(screen, world)).bounds(screen.width - 108, 8, 100, 20).build());
		}
	}

	static void tick(Minecraft mc) {
		if (mc.level == null) {
			if (playing) {
				playing = false;
				joined = null;
				ANNOUNCED.clear();
			}
			return;
		}
		WorldEntry world = world();
		if (world == null || mc.player == null) {
			return;
		}
		if (!playing) {
			playing = true;
			ticks = 0;
		}
		if (ticks++ % CHECK_TICKS == 0 && !checking) {
			checking = true;
			Thread.ofPlatform().daemon().name("SelfHost messages").start(() -> check(mc, world));
		}
	}

	private static void check(Minecraft mc, WorldEntry world) {
		try {
			List<Message> unread = Services.mailbox(world).unread(world);
			mc.execute(() -> announce(mc, world, unread));
		} catch (IOException | RuntimeException e) {
			Services.LOGGER.warn("Could not check the messages of {}", world.name, e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} finally {
			checking = false;
		}
	}

	private static void announce(Minecraft mc, WorldEntry world, List<Message> unread) {
		if (mc.player == null || world() != world) {
			return; // left meanwhile
		}
		String senders = unread.stream().filter(m -> ANNOUNCED.add(m.id())).map(Message::from).distinct().collect(Collectors.joining(", "));
		if (!senders.isEmpty()) {
			HostSession.say(mc, Lang.get("selfhostworlds.messages.new", senders));
		}
	}
}
