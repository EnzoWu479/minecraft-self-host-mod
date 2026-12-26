package dev.selfhost.sync;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import dev.selfhost.Lang;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Logins, known worlds and local world copies. Lives in the user's home, not in the game folder,
 * so exporting a modpack never leaks a Google login.
 */
public final class LocalStore {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static final class Data {
		String deviceId = UUID.randomUUID().toString();
		String ownClientId = "";
		String ownClientSecret = "";
		Map<String, String> refreshTokens = new HashMap<>();
		List<WorldEntry> worlds = new ArrayList<>();
	}

	private final Path root;
	private final Data data;
	private FileLock lock;

	public LocalStore(Path root) throws IOException {
		this.root = root;
		Files.createDirectories(worldsDir());
		Files.createDirectories(tempDir());
		Path file = root.resolve("config.json");
		if (Files.exists(file)) {
			try {
				Data read = GSON.fromJson(Files.readString(file), Data.class);
				if (read == null) {
					throw new IOException(Lang.get("selfhostworlds.error.config_empty", file));
				}
				data = read;
			} catch (JsonParseException e) {
				throw new IOException(Lang.get("selfhostworlds.error.config_invalid", file), e);
			}
		} else {
			data = new Data();
			save();
		}
	}

	public Path worldsDir() {
		return root.resolve("worlds");
	}

	public Path tempDir() {
		return root.resolve("temp");
	}

	/** Folder name doubles as the Minecraft level id. */
	public Path worldDir(WorldEntry entry) {
		return worldsDir().resolve(entry.folderId);
	}

	public String deviceId() {
		return data.deviceId;
	}

	public synchronized List<WorldEntry> worlds() {
		return List.copyOf(data.worlds);
	}

	public synchronized void add(WorldEntry entry) throws IOException {
		data.worlds.removeIf(w -> w.folderId.equals(entry.folderId));
		data.worlds.add(entry);
		save();
	}

	public synchronized void remove(WorldEntry entry) throws IOException {
		data.worlds.remove(entry);
		save();
	}

	public synchronized void update(WorldEntry entry, Runnable change) throws IOException {
		change.run();
		save();
	}

	public synchronized String ownClientId() {
		return data.ownClientId;
	}

	public synchronized String ownClientSecret() {
		return data.ownClientSecret;
	}

	public synchronized void setOwnClient(String id, String secret) throws IOException {
		data.ownClientId = id;
		data.ownClientSecret = secret;
		save();
	}

	public synchronized String refreshToken(String clientId) {
		return data.refreshTokens.get(clientId);
	}

	public synchronized void setRefreshToken(String clientId, String token) throws IOException {
		data.refreshTokens.put(clientId, token);
		save();
	}

	/**
	 * True when this is the only running game using this folder, meaning any lease left by this
	 * PC is from a game that already closed. Held until the process exits.
	 */
	public synchronized boolean holdsDevice() {
		if (lock == null) {
			try {
				FileChannel channel = FileChannel.open(root.resolve("device.lock"), StandardOpenOption.CREATE, StandardOpenOption.WRITE);
				lock = channel.tryLock();
				if (lock == null) {
					channel.close();
				}
			} catch (IOException | OverlappingFileLockException e) {
				return false;
			}
		}
		return lock != null;
	}

	private void save() throws IOException {
		Path temp = Files.createTempFile(root, "config", ".tmp");
		Files.writeString(temp, GSON.toJson(data));
		Files.move(temp, root.resolve("config.json"), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}
}
