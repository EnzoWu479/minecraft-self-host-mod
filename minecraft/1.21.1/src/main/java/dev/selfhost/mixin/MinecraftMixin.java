package dev.selfhost.mixin;

import dev.selfhost.HostSession;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Shadow
	private void runTick(boolean tick) {
		throw new AssertionError();
	}

	@Inject(method = "close", at = @At("HEAD"))
	private void selfhost$finishUpload(CallbackInfo info) {
		Minecraft mc = (Minecraft) (Object) this;
		HostSession.finishBeforeExit(mc, () -> {
			long frameEnd = Util.getNanos() + 16_000_000L;
			runTick(false); // also handles window events
			mc.managedBlock(() -> Util.getNanos() > frameEnd);
		});
	}
}
