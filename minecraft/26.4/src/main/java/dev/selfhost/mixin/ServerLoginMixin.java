package dev.selfhost.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.GameProfile;
import dev.selfhost.HostSession;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerLoginPacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ServerLoginPacketListenerImpl.class)
abstract class ServerLoginMixin {
	@Shadow
	@Final
	private MinecraftServer server;

	/** Vanilla logs unverified guests in with a bare name; look their skin up first, off the network thread. */
	@WrapOperation(method = "handleHello", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/server/network/ServerLoginPacketListenerImpl;startOfflineClientVerification(Lcom/mojang/authlib/GameProfile;)V"))
	private void selfhost$completeGuest(ServerLoginPacketListenerImpl self, GameProfile profile, Operation<Void> login,
			@Local(argsOnly = true) ServerboundHelloPacket packet) {
		HostSession session = HostSession.of(server);
		if (session == null || profile == server.getSingleplayerProfile()) {
			login.call(self, profile);
			return;
		}
		Thread.ofPlatform().daemon().name("SelfHost guest login")
				.start(() -> login.call(self, session.completeGuest(profile, packet.profileId())));
	}
}
