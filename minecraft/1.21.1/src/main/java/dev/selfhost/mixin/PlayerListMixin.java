package dev.selfhost.mixin;

import dev.selfhost.HostSession;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.minecraft.world.level.storage.PlayerDataStorage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

@Mixin(PlayerList.class)
abstract class PlayerListMixin {
	@Shadow
	@Final
	private MinecraftServer server;
	@Shadow
	@Final
	private PlayerDataStorage playerIo;

	/** Vanilla gives the host the player stored in level.dat, which is the previous host; everyone keeps their own things. */
	@Inject(method = "load", at = @At("HEAD"), cancellable = true)
	private void selfhost$ownData(ServerPlayer player, CallbackInfoReturnable<Optional<CompoundTag>> info) {
		if (HostSession.of(server) != null) {
			info.setReturnValue(playerIo.load(player));
		}
	}
}
