package dev.selfhost.mc;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Util;

import java.net.URI;
import java.util.UUID;

/** The part of {@link Game} that differs between 26.x versions. */
final class Compat {
	private Compat() {
	}

	static void openUri(URI uri) {
		Util.getPlatform().openUri(uri);
	}

	static boolean publish(IntegratedServer server, int port) {
		return server.publishServer(MinecraftServer.MultiplayerScope.LAN, null, false, port);
	}

	static GameProfile fetchProfile(MinecraftServer server, UUID account) {
		ProfileResult result = server.services().sessionService().fetchProfile(account, true);
		return result == null ? null : result.profile();
	}
}
