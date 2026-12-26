package dev.selfhost.test;

import com.mojang.blaze3d.platform.InputConstants;
import dev.selfhost.ui.SelfHostScreen;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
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
 * and Bia quits the whole game. Everyone must keep their own inventory throughout.
 */
public class TwoPlayersTest implements FabricClientGameTest {
	private static final Path SIGNALS = Path.of(System.getProperty("selfhost.dir")).resolveSibling("signals");
	private ClientGameTestContext game;

	@Override
	public void runTest(ClientGameTestContext context) {
		game = context;
		if (System.getProperty("selfhost.role").equals("ana")) {
			ana();
		} else {
			bia();
		}
	}

	private void ana() {
		try (TestSingleplayerContext world = game.worldBuilder().create()) {
			world.getServer().runCommand("give @a minecraft:diamond 7");
			until("diamonds", mc -> count(mc, Items.DIAMOND) == 7);
		}
		game.takeScreenshot("1-title");
		game.clickScreenButton("Self-Host Worlds");
		game.waitTicks(5);
		game.takeScreenshot("2-empty");
		game.clickScreenButton("Compartilhar mundo");
		game.waitTicks(5);
		game.takeScreenshot("3-pick");
		game.clickScreenButton("Compartilhar");
		untilButton("Voltar");
		game.takeScreenshot("4-invite");
		game.clickScreenButton("Voltar");
		game.waitTicks(30);
		game.takeScreenshot("4b-list");

		play();
		until("hosting", mc -> mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
		check(count(Items.DIAMOND) == 7, "Ana keeps her singleplayer inventory after sharing");
		signal("ana-online");
		until("Bia in the world", mc -> mc.getSingleplayerServer().getPlayerCount() == 2);
		game.runOnClient(mc -> mc.getSingleplayerServer().execute(() -> mc.getSingleplayerServer().getCommands()
				.performPrefixedCommand(mc.getSingleplayerServer().createCommandSourceStack(), "give jeb_ minecraft:emerald 3")));
		check(game.computeOnClient(mc -> {
			var guest = mc.getConnection().getPlayerInfo("jeb_").getProfile();
			return guest.id().version() == 3 && guest.properties().containsKey("textures");
		}), "a guest with an original account has their skin and the name-based id");
		await("bia-has-emeralds");
		game.takeScreenshot("5-hosting");
		leave();
		game.takeScreenshot("6-saving");
		until("upload finished", mc -> mc.gui.screen() instanceof SelfHostScreen);
		signal("ana-left");

		await("bia-online");
		play();
		until("joined Bia", mc -> mc.player != null && mc.getSingleplayerServer() == null);
		until("own inventory as guest", mc -> count(mc, Items.DIAMOND) == 7);
		check(count(Items.EMERALD) == 0, "Ana does not get Bia's items");
		signal("ana-joined");
		until("Bia closed", mc -> mc.player == null && mc.level == null);
		game.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
	}

	private void bia() {
		await("ana-online");
		game.clickScreenButton("Self-Host Worlds");
		game.waitTicks(60);
		game.takeScreenshot("1-ana-playing");
		clickWorldButton("Jogar");
		until("joined Ana", mc -> mc.player != null && mc.getSingleplayerServer() == null);
		until("emeralds", mc -> count(mc, Items.EMERALD) == 3);
		check(count(Items.DIAMOND) == 0, "Bia does not get Ana's items");
		signal("bia-has-emeralds");
		until("Ana closed", mc -> mc.player == null && mc.level == null);

		await("ana-left");
		game.setScreen(() -> new net.minecraft.client.gui.screens.TitleScreen());
		game.waitTicks(5);
		game.clickScreenButton("Self-Host Worlds");
		game.waitTicks(5);
		play();
		until("hosting", mc -> mc.getSingleplayerServer() != null && mc.getSingleplayerServer().isPublished());
		check(count(Items.EMERALD) == 3 && count(Items.DIAMOND) == 0, "Bia hosts with her own inventory, not Ana's");
		signal("bia-online");
		await("ana-joined");
		game.takeScreenshot("2-hosting");
		// Quits the whole game with the world open, which must still upload it before the process ends.
		game.runOnClient(Minecraft::stop);
		until("process exit", mc -> false);
	}

	private void play() {
		game.waitTicks(5);
		clickWorldButton("Jogar");
	}

	/** Clicks with the mouse, because the framework only finds buttons outside lists. */
	private void clickWorldButton(String text) {
		double[] target = game.computeOnClient(mc -> {
			AbstractWidget button = findButton(mc.gui.screen(), text);
			check(button != null && button.active, "button " + text + " is available");
			int scale = mc.getWindow().getGuiScale();
			return new double[]{(button.getX() + button.getWidth() / 2.0) * scale, (button.getY() + button.getHeight() / 2.0) * scale};
		});
		game.getInput().setCursorPos(target[0], target[1]);
		game.waitTick();
		game.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		game.waitTick();
		check(!game.computeOnClient(mc -> mc.gui.screen() instanceof SelfHostScreen), text + " reacts to the click");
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
		game.runOnClient(mc -> mc.execute(() -> mc.disconnectFromWorld(net.minecraft.network.chat.Component.literal("bye"))));
		until("left", mc -> mc.level == null && mc.getSingleplayerServer() == null);
		game.waitTicks(2);
	}

	private int count(Item item) {
		return game.computeOnClient(mc -> count(mc, item));
	}

	private static int count(Minecraft mc, Item item) {
		return mc.player == null ? -1 : mc.player.getInventory().countItem(item);
	}

	private void untilButton(String text) {
		Instant deadline = Instant.now().plus(Duration.ofSeconds(60));
		while (!game.computeOnClient(mc -> mc.gui.screen() instanceof dev.selfhost.ui.FormScreen)) {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Timed out waiting for " + text);
			}
			game.waitTick();
		}
	}

	private void until(String what, Predicate<Minecraft> condition) {
		System.out.println("[test] waiting: " + what);
		Instant deadline = Instant.now().plus(Duration.ofSeconds(90));
		game.waitFor(mc -> {
			if (Instant.now().isAfter(deadline)) {
				throw new AssertionError("Timed out waiting for: " + what + " (screen " + mc.gui.screen() + ")");
			}
			return condition.test(mc);
		}, ClientGameTestContext.NO_TIMEOUT);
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
