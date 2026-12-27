package dev.selfhost.test;

import dev.selfhost.Lang;
import dev.selfhost.mc.Game;
import dev.selfhost.ui.FormScreen;
import dev.selfhost.ui.MessagesScreen;
import dev.selfhost.ui.SelfHostScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Predicate;

/**
 * Two real games against a fake Drive: Ana shares and hosts, Bia joins, Ana leaves, Bia hosts, Ana joins,
 * and Bia quits the whole game. Meanwhile they leave each other messages. Everyone must keep their own inventory throughout.
 */
final class TwoPlayersTest {
	private static final Path SIGNALS = Path.of(System.getProperty("selfhost.dir")).resolveSibling("signals");
	private final TestGame game;

	TwoPlayersTest(TestGame game) {
		this.game = game;
	}

	void run() {
		if (System.getProperty("selfhost.role").equals("ana")) {
			ana();
		} else {
			bia();
		}
	}

	private void ana() {
		game.inNewWorld(() -> {
			command("give @a minecraft:diamond 7");
			until("diamonds", mc -> count(mc, Items.DIAMOND) == 7);
		});
		game.screenshot("1-title");
		click("Self-Host Worlds");
		game.waitTicks(5);
		game.screenshot("2-empty");
		click(Lang.get("selfhostworlds.list.share"));
		game.waitTicks(5);
		game.screenshot("3-pick");
		click(Lang.get("selfhostworlds.pick.share"));
		until("invite", mc -> Game.screen() instanceof FormScreen);
		game.screenshot("4-invite");
		click(Lang.get("gui.back"));
		game.waitTicks(30);
		game.screenshot("4b-list");

		play();
		until("hosting", mc -> mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
		check(count(Items.DIAMOND) == 7, "Ana keeps her singleplayer inventory after sharing");
		signal("ana-online");
		until("Bia in the world", mc -> mc.getSingleplayerServer().getPlayerCount() == 2);
		command("give jeb_ minecraft:emerald 3");
		check(game.get(mc -> {
			var guest = mc.getConnection().getPlayerInfo("jeb_").getProfile();
			return Game.id(guest).version() == 3 && Game.hasSkin(guest);
		}), "a guest with an original account has their skin and the name-based id");
		await("bia-has-emeralds");
		game.screenshot("5-hosting");
		leave();
		game.screenshot("6-saving");
		until("upload finished", mc -> Game.screen() instanceof SelfHostScreen);
		signal("ana-left");

		await("bia-online");
		click(Lang.get("selfhostworlds.messages.count", 1));
		until("messages", mc -> Game.screen() instanceof MessagesScreen);
		game.screenshot("7-messages");
		click(Lang.get("selfhostworlds.messages.read"));
		game.waitTicks(5);
		game.screenshot("8-message");
		click(Lang.get("selfhostworlds.messages.reply"));
		fill(Lang.get("selfhostworlds.messages.text"), "Obrigada!");
		game.screenshot("9-reply");
		click(Lang.get("selfhostworlds.messages.send"));
		until("sent", mc -> Game.screen() instanceof MessagesScreen);
		game.screenshot("10-sent");
		click(Lang.get("gui.back"));
		play();
		until("joined Bia", mc -> mc.player != null && mc.getSingleplayerServer() == null);
		until("own inventory as guest", mc -> count(mc, Items.DIAMOND) == 7);
		check(count(Items.EMERALD) == 0, "Ana does not get Bia's items");
		signal("ana-joined");
		until("Bia closed", mc -> mc.player == null && mc.level == null);
		game.run(mc -> Game.show(new TitleScreen()));
	}

	private void bia() {
		await("ana-online");
		click("Self-Host Worlds");
		game.waitTicks(60);
		game.screenshot("1-ana-playing");
		click(Lang.get("selfhostworlds.list.play"));
		until("joined Ana", mc -> mc.player != null && mc.getSingleplayerServer() == null);
		until("emeralds", mc -> count(mc, Items.EMERALD) == 3);
		check(count(Items.DIAMOND) == 0, "Bia does not get Ana's items");
		signal("bia-has-emeralds");
		until("Ana closed", mc -> mc.player == null && mc.level == null);

		await("ana-left");
		game.run(mc -> Game.show(new TitleScreen()));
		game.waitTicks(5);
		click("Self-Host Worlds");
		game.waitTicks(5);
		// Nobody is playing now, and Ana only sees this later.
		click(Lang.get("selfhostworlds.messages.title"));
		click(Lang.get("selfhostworlds.messages.write"));
		fill(Lang.get("selfhostworlds.messages.recipient"), "Ana");
		fill(Lang.get("selfhostworlds.messages.text"), "Deixei ferro no baú perto da ponte. ".repeat(8).strip());
		click(Lang.get("selfhostworlds.messages.send"));
		until("sent", mc -> Game.screen() instanceof MessagesScreen);
		click(Lang.get("gui.back"));
		play();
		until("hosting", mc -> mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
		check(count(Items.EMERALD) == 3 && count(Items.DIAMOND) == 0, "Bia hosts with her own inventory, not Ana's");
		signal("bia-online");
		await("ana-joined");
		String notice = Lang.get("selfhostworlds.messages.new", "Ana");
		until("message notice in the chat", mc -> logged(notice));
		game.screenshot("2-hosting");
		game.run(mc -> Game.show(new PauseScreen(true)));
		game.waitTicks(5);
		game.screenshot("3-pause");
		click(Lang.get("selfhostworlds.messages.title"));
		until("messages while playing", mc -> Game.screen() instanceof MessagesScreen);
		game.screenshot("4-messages");
		// Quits the whole game with the world open, which must still upload it before the process ends.
		game.run(Minecraft::stop);
		until("process exit", mc -> false);
	}

	private void play() {
		game.waitTicks(5);
		click(Lang.get("selfhostworlds.list.play"));
	}

	/** Clicks with the mouse, so that it also proves the button is where it is drawn and reacts. */
	private void click(String text) {
		until("button " + text, mc -> {
			AbstractWidget button = Game.screen() == null ? null : findButton(Game.screen(), text);
			return button != null && button.active && button.getX() + button.getY() > 0;
		});
		double[] target = game.get(mc -> {
			AbstractWidget button = findButton(Game.screen(), text);
			return new double[]{button.getX() + button.getWidth() / 2.0, button.getY() + button.getHeight() / 2.0};
		});
		Object before = game.get(mc -> Game.screen());
		game.click(target[0], target[1]);
		until("reaction to " + text, mc -> Game.screen() != before);
	}

	private void fill(String label, String text) {
		until("field " + label, mc -> Game.screen() != null && findButton(Game.screen(), label) instanceof EditBox);
		game.get(mc -> {
			((EditBox) findButton(Game.screen(), label)).setValue(text);
			return null;
		});
	}

	/** The game writes the chat to its log. */
	private static boolean logged(String text) {
		try {
			return Files.readString(Path.of("logs/latest.log")).contains(text);
		} catch (IOException e) {
			return false;
		}
	}

	private void command(String command) {
		game.run(mc -> mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands()
				.performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), command)));
	}

	private static AbstractWidget findButton(ContainerEventHandler parent, String text) {
		for (GuiEventListener child : parent.children()) {
			if (child instanceof AbstractWidget widget && widget.getMessage().getString().equals(text)) {
				return widget;
			}
			if (child instanceof ContainerEventHandler container) {
				AbstractWidget found = findButton(container, text);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private void leave() {
		game.run(game::leave);
		until("left", mc -> mc.level == null && mc.getSingleplayerServer() == null);
		game.waitTicks(2);
	}

	private int count(Item item) {
		return game.get(mc -> count(mc, item));
	}

	private static int count(Minecraft mc, Item item) {
		return mc.player == null ? -1 : mc.player.getInventory().countItem(item);
	}

	private void until(String what, Predicate<Minecraft> condition) {
		System.out.println("[test] waiting: " + what);
		Instant deadline = Instant.now().plus(Duration.ofSeconds(90));
		while (!game.get(condition::test)) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Timed out waiting for: " + what + " (screen " + game.get(mc -> Game.screen()) + ")");
			}
			game.waitTicks(1);
		}
	}

	private void await(String signal) {
		until("signal " + signal, mc -> Files.exists(SIGNALS.resolve(signal)));
	}

	private static void signal(String name) {
		try {
			Files.createDirectories(SIGNALS);
			Files.writeString(SIGNALS.resolve(name), "");
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
	}

	private static void check(boolean ok, String message) {
		if (!ok) {
			throw new AssertionError(message);
		}
		System.out.println("[test] ok: " + message);
	}
}
