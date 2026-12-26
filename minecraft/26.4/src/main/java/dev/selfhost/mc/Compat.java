package dev.selfhost.mc;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.services.ProfileResult;
import com.mojang.blaze3d.Blaze3D;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;

import java.net.URI;
import java.util.UUID;

/** The part of {@link Game} that differs between 26.x versions. */
final class Compat {
	private Compat() {
	}

	static void openUri(URI uri) {
		Blaze3D.openUri(uri);
	}

	static boolean publish(IntegratedServer server, int port) {
		return server.publishServer(MinecraftServer.MultiplayerScope.LAN, false, port);
	}

	static GameProfile fetchProfile(MinecraftServer server, UUID account) {
		ProfileResult result = server.services().sessionService().fetchProfile(account, true);
		return result == null ? null : result.profile();
	}
}
