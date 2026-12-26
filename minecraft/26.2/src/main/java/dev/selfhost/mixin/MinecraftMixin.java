package dev.selfhost.mixin;

import dev.selfhost.HostSession;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
	@Inject(method = "close", at = @At("HEAD"))
	private void selfhost$finishUpload(CallbackInfo info) {
		Minecraft mc = (Minecraft) (Object) this;
		HostSession.finishBeforeExit(mc, () -> {
			long frameEnd = Util.getNanos() + 16_000_000L;
			RenderSystem.pollEvents();
			mc.renderFrame(false);
			mc.managedBlock(() -> Util.getNanos() > frameEnd);
		});
	}
}
