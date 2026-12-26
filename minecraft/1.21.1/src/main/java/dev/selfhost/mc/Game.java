package dev.selfhost.mc;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.yggdrasil.ProfileResult;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.SharedConstants;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.MinecraftServer;

import java.net.URI;
import java.util.List;
import java.util.UUID;

/** What the mod needs from Minecraft, under the same names in every version. */
public final class Game {
	private Game() {
	}

	public static void show(Screen screen) {
		Minecraft.getInstance().setScreen(screen);
	}

	public static Screen screen() {
		return Minecraft.getInstance().screen;
	}

	public static List<AbstractWidget> widgets(Screen screen) {
		return Screens.getButtons(screen);
	}

	public static void openUri(URI uri) {
		Util.getPlatform().openUri(uri);
	}

	public static String version() {
		return SharedConstants.getCurrentVersion().getName();
	}

	public static int dataVersion() {
		return SharedConstants.getCurrentVersion().getDataVersion().getVersion();
	}

	/** Opens the running world to the network, without cheats for guests. */
	public static boolean publish(IntegratedServer server, int port) {
		return server.publishServer(null, false, port);
	}

	public static UUID id(GameProfile profile) {
		return profile.getId();
	}

	public static String name(GameProfile profile) {
		return profile.getName();
	}

	/** A profile with the skin of another one. */
	public static GameProfile withSkin(UUID id, String name, GameProfile skin) {
		GameProfile profile = new GameProfile(id, name);
		profile.getProperties().putAll(skin.getProperties());
		return profile;
	}

	public static boolean hasSkin(GameProfile profile) {
		return profile.getProperties().containsKey("textures");
	}

	/** Asks Mojang who an account is; null when there is no such account. Blocks on the network. */
	public static GameProfile fetchProfile(MinecraftServer server, UUID account) {
		ProfileResult result = server.getSessionService().fetchProfile(account, true);
		return result == null ? null : result.profile();
	}
}
