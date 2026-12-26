package dev.selfhost.test;

import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;
import java.util.function.Function;

/** Runs the test on its own thread, because Fabric has no client test framework for this version. */
public class ThreadTest implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Thread.ofPlatform().daemon().name("Test").start(() -> {
			try {
				Driver game = new Driver();
				while (Minecraft.getInstance() == null || !game.get(mc -> mc.screen instanceof TitleScreen && mc.getOverlay() == null)) {
					game.waitTicks(1);
				}
				new TwoPlayersTest(game).run();
				game.run(Minecraft::stop);
			} catch (Throwable e) {
				e.printStackTrace();
				Runtime.getRuntime().halt(1);
			}
		});
	}

	private static class Driver implements TestGame {
		@Override
		public void inNewWorld(Runnable body) {
			run(mc -> mc.createWorldOpenFlows().createFreshLevel("New World",
					new LevelSettings("New World", GameType.CREATIVE, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
					new WorldOptions(1, false, false), WorldPresets::createNormalWorldDimensions, new TitleScreen()));
			until(mc -> mc.player != null && mc.screen == null);
			body.run();
			run(this::leave);
			until(mc -> mc.screen instanceof TitleScreen && mc.level == null);
		}

		private void until(Function<Minecraft, Boolean> condition) {
			while (!get(condition)) {
				waitTicks(1);
			}
		}

		@Override
		public void leave(Minecraft mc) {
			mc.level.disconnect();
			mc.disconnect(new GenericMessageScreen(Component.literal("bye")));
			mc.setScreen(new TitleScreen());
		}

		@Override
		public void screenshot(String name) {
			waitTicks(4);
			run(mc -> Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> { }));
			waitTicks(4);
		}

		@Override
		public void click(double x, double y) {
			run(mc -> {
				var screen = mc.screen;
				screen.mouseMoved(x, y);
				screen.mouseClicked(x, y, 0);
				screen.mouseReleased(x, y, 0);
			});
		}

		@Override
		public void waitTicks(int ticks) {
			try {
				Thread.sleep(50L * ticks);
			} catch (InterruptedException e) {
				throw new IllegalStateException(e);
			}
		}

		@Override
		public <T> T get(Function<Minecraft, T> question) {
			Minecraft mc = Minecraft.getInstance();
			while (true) {
				try {
					return mc.submit(() -> question.apply(mc)).get(10, TimeUnit.SECONDS);
				} catch (TimeoutException e) {
					// The game drops pending tasks when it leaves a world, so ask again.
				} catch (InterruptedException | ExecutionException e) {
					throw new IllegalStateException(e);
				}
			}
		}

		@Override
		public void run(Consumer<Minecraft> action) {
			Minecraft mc = Minecraft.getInstance();
			mc.tell(() -> action.accept(mc));
		}
	}
}
