package dev.selfhost.test;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Function;

public class FabricTest implements FabricClientGameTest {
	@Override
	public void runTest(ClientGameTestContext context) {
		new TwoPlayersTest(new Driver(context)).run();
	}

	private record Driver(ClientGameTestContext context) implements TestGame {
		@Override
		public void inNewWorld(Runnable body) {
			try (TestSingleplayerContext ignored = context.worldBuilder().create()) {
				body.run();
			}
		}

		@Override
		public void leave(Minecraft mc) {
			mc.disconnectFromWorld(Component.literal("bye"));
		}

		@Override
		public void screenshot(String name) {
			context.takeScreenshot(name);
		}

		@Override
		public void click(double x, double y) {
			int scale = get(mc -> mc.getWindow().getGuiScale());
			context.getInput().setCursorPos(x * scale, y * scale);
			context.waitTick();
			context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
		}

		@Override
		public void waitTicks(int ticks) {
			context.waitTicks(ticks);
		}

		@Override
		public <T> T get(Function<Minecraft, T> question) {
			return context.computeOnClient(question::apply);
		}

		@Override
		public void run(Consumer<Minecraft> action) {
			context.runOnClient(mc -> mc.execute(() -> action.accept(mc)));
		}
	}
}
