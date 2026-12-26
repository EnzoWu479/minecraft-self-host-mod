package dev.selfhost.mixin;

import dev.selfhost.HostSession;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.players.NameAndId;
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

	/** Vanilla gives the host whatever the previous host carried; in a shared world everyone keeps their own things. */
	@Inject(method = "loadPlayerData", at = @At("HEAD"), cancellable = true)
	private void selfhost$ownData(NameAndId player, CallbackInfoReturnable<Optional<CompoundTag>> info) {
		if (HostSession.of(server) == null) {
			return;
		}
		Optional<CompoundTag> data = playerIo.load(player);
		if (data.isEmpty() && server.isSingleplayerOwner(player)) {
			// First time after sharing a singleplayer world: it is still stored under the account's UUID.
			data = playerIo.load(new NameAndId(Minecraft.getInstance().getUser().getProfileId(), player.name()));
		}
		info.setReturnValue(data);
	}
}
