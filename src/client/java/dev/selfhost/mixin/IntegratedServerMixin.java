package dev.selfhost.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import dev.selfhost.HostSession;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelStorageSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(IntegratedServer.class)
abstract class IntegratedServerMixin {
	@Inject(method = "<init>", at = @At("TAIL"))
	private void selfhost$created(CallbackInfo info, @Local(argsOnly = true) LevelStorageSource.LevelStorageAccess access) {
		HostSession.serverCreated((IntegratedServer) (Object) this, access.getLevelId());
	}
}
