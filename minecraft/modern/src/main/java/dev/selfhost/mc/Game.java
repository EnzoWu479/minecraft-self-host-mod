package dev.selfhost.mc;

import com.mojang.authlib.GameProfile;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.SharedConstants;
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
		Minecraft.getInstance().gui.setScreen(screen);
	}

	public static Screen screen() {
		return Minecraft.getInstance().gui.screen();
	}

	public static List<AbstractWidget> widgets(Screen screen) {
		return Screens.getWidgets(screen);
	}

	public static void openUri(URI uri) {
		Compat.openUri(uri);
	}

	public static String version() {
		return SharedConstants.getCurrentVersion().name();
	}

	public static int dataVersion() {
		return SharedConstants.getCurrentVersion().dataVersion().version();
	}

	/** Opens the running world to the network, without cheats for guests. */
	public static boolean publish(IntegratedServer server, int port) {
		return Compat.publish(server, port);
	}

	public static UUID id(GameProfile profile) {
		return profile.id();
	}

	public static String name(GameProfile profile) {
		return profile.name();
	}

	/** A profile with the skin of another one. */
	public static GameProfile withSkin(UUID id, String name, GameProfile skin) {
		return new GameProfile(id, name, skin.properties());
	}

	public static boolean hasSkin(GameProfile profile) {
		return profile.properties().containsKey("textures");
	}

	/** Asks Mojang who an account is; null when there is no such account. Blocks on the network. */
	public static GameProfile fetchProfile(MinecraftServer server, UUID account) {
		return Compat.fetchProfile(server, account);
	}
}
