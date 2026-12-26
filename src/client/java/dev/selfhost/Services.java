package dev.selfhost;

import com.mojang.blaze3d.Blaze3D;
import dev.selfhost.drive.DriveClient;
import dev.selfhost.drive.GoogleAuth;
import dev.selfhost.sync.LocalStore;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import dev.selfhost.ui.SelfHostScreen;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;

/** Shared objects, created on first use so a broken config never stops the game from starting. */
public final class Services {
	public static final Logger LOGGER = LoggerFactory.getLogger("Self-Host Worlds");
	private static final Duration SETTLE = Duration.ofSeconds(4);

	private static LocalStore store;
	private static HttpClient http;
	private static final Map<String, DriveClient> DRIVES = new HashMap<>();

	private Services() {
	}

	static void open(Screen parent) {
		Minecraft mc = Minecraft.getInstance();
		try {
			if (store == null) {
				store = new LocalStore(Path.of(System.getProperty("selfhost.dir",
						Path.of(System.getProperty("user.home"), ".selfhost-worlds").toString())));
			}
			mc.gui.setScreen(new SelfHostScreen(parent));
		} catch (IOException e) {
			LOGGER.error("Could not read local data", e);
			mc.gui.setScreen(new AlertScreen(() -> mc.gui.setScreen(parent), Component.literal("Self-Host Worlds"),
					Component.literal(e.getMessage())));
		}
	}

	public static LocalStore store() {
		return store;
	}

	private static synchronized HttpClient http() {
		if (http == null) {
			http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(15)).build();
		}
		return http;
	}

	public static synchronized DriveClient drive(String clientId, String clientSecret) throws IOException {
		String token = store.refreshToken(clientId);
		if (token == null) {
			throw new IOException("Entre com sua conta Google primeiro (botão \"Conta Google\").");
		}
		String fake = System.getProperty("selfhost.fakeDrive");
		if (fake != null && FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return DRIVES.computeIfAbsent(clientId, id -> DriveClient.forTesting(http(), fake));
		}
		return DRIVES.computeIfAbsent(clientId, id -> new DriveClient(http(), new GoogleAuth(http(), clientId, clientSecret, token)));
	}

	/** Blocks until the player finishes signing in on the browser. */
	public static void login(String clientId, String clientSecret) throws IOException, InterruptedException {
		String token = GoogleAuth.login(http(), clientId, clientSecret, uri -> Minecraft.getInstance().execute(() -> Blaze3D.openUri(uri)));
		synchronized (Services.class) {
			store.setRefreshToken(clientId, token);
			DRIVES.remove(clientId);
		}
	}

	public static WorldSync sync(WorldEntry entry) throws IOException {
		Minecraft mc = Minecraft.getInstance();
		var version = SharedConstants.getCurrentVersion();
		return new WorldSync(drive(entry.clientId, entry.clientSecret), store,
				new WorldSync.Player(mc.getUser().getName(), store.deviceId(), version.name(), version.dataVersion().version()),
				mc.getLevelSource().getBaseDir(), mc.getLevelSource().getBackupPath(), SETTLE);
	}
}
