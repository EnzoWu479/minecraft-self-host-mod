package dev.selfhost.drive;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.DoubleConsumer;

/** The few storage operations the mod needs; Google Drive in the game, in-memory in tests. */
public interface RemoteStore {
	/** Every file directly inside the folder, excluding trashed ones. */
	List<RemoteFile> list(String folderId) throws IOException, InterruptedException;

	RemoteFile createEmpty(String folderId, String name, Map<String, String> properties) throws IOException, InterruptedException;

	/** Merges the given properties into the file and bumps its modified time. */
	RemoteFile updateProperties(String fileId, Map<String, String> properties) throws IOException, InterruptedException;

	RemoteFile upload(String folderId, String name, Path source, Map<String, String> properties, DoubleConsumer progress)
			throws IOException, InterruptedException;

	void download(RemoteFile file, Path target, DoubleConsumer progress) throws IOException, InterruptedException;

	/** Creates a folder inside the given one and returns its id. */
	String createFolder(String parentId, String name, Map<String, String> properties) throws IOException, InterruptedException;

	void move(String fileId, String fromFolderId, String toFolderId) throws IOException, InterruptedException;

	/** Replaces the file's content. */
	void writeJson(String fileId, String json) throws IOException, InterruptedException;

	/** Puts a world folder owned by this account under the mod's main folder with the given name; others are left alone. */
	void placeWorldFolder(String folderId, String name) throws IOException, InterruptedException;

	void delete(String fileId) throws IOException, InterruptedException;

	/** The server's clock as of the last response, so PCs with a wrong clock still agree on lease expiry. */
	Instant serverTime();
}
