package dev.selfhost;

import dev.selfhost.drive.DriveClient;
import dev.selfhost.drive.GoogleAuth;
import dev.selfhost.mc.Game;
import dev.selfhost.sync.LocalStore;
import dev.selfhost.sync.Mailbox;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import dev.selfhost.ui.SelfHostScreen;
import net.fabricmc.loader.api.FabricLoader;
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
			Game.show(new SelfHostScreen(parent));
		} catch (IOException e) {
			LOGGER.error("Could not read local data", e);
			Game.show(new AlertScreen(() -> Game.show(parent), Component.literal("Self-Host Worlds"),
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
			throw new IOException(Lang.get("selfhostworlds.account.required"));
		}
		String fake = System.getProperty("selfhost.fakeDrive");
		if (fake != null && FabricLoader.getInstance().isDevelopmentEnvironment()) {
			return DRIVES.computeIfAbsent(clientId, id -> DriveClient.forTesting(http(), fake));
		}
		return DRIVES.computeIfAbsent(clientId, id -> new DriveClient(http(), new GoogleAuth(http(), clientId, clientSecret, token)));
	}

	/** Blocks until the player finishes signing in on the browser. */
	public static void login(String clientId, String clientSecret) throws IOException, InterruptedException {
		String token = GoogleAuth.login(http(), clientId, clientSecret, uri -> Minecraft.getInstance().execute(() -> Game.openUri(uri)));
		synchronized (Services.class) {
			store.setRefreshToken(clientId, token);
			DRIVES.remove(clientId);
		}
	}

	public static Mailbox mailbox(WorldEntry entry) throws IOException {
		return new Mailbox(drive(entry.clientId, entry.clientSecret), Minecraft.getInstance().getUser().getName());
	}

	public static WorldSync sync(WorldEntry entry) throws IOException {
		Minecraft mc = Minecraft.getInstance();
		return new WorldSync(drive(entry.clientId, entry.clientSecret), store,
				new WorldSync.Player(mc.getUser().getName(), store.deviceId(), Game.version(), Game.dataVersion()),
				mc.getLevelSource().getBaseDir(), mc.getLevelSource().getBackupPath(), SETTLE);
	}
}
