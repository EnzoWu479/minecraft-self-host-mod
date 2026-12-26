package dev.selfhost;

import dev.selfhost.drive.DriveException;
import dev.selfhost.drive.RemoteFile;
import dev.selfhost.drive.RemoteStore;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.DoubleConsumer;

/** Drive shared by several accounts, with the same ownership rule: only the owner deletes a file. */
final class FakeStore {
	private record Stored(RemoteFile file, String owner, byte[] content, String folder) {
	}

	private final Map<String, Stored> files = new TreeMap<>();
	private int nextId;
	Instant now = Instant.parse("2026-12-26T12:00:00Z");
	boolean failUploads;
	int failNextUploads;
	boolean loseAnswer;
	int uploadAttempts;
	boolean driveFull;
	boolean movesAllowed = true;
	String placedAs;
	boolean failOrganizing;

	RemoteStore as(String account) {
		return new RemoteStore() {
			@Override
			public List<RemoteFile> list(String folderId) {
				synchronized (FakeStore.this) {
					return files.values().stream().filter(s -> s.folder().equals(folderId)).map(s -> withOwner(s.file(), s.owner().equals(account))).toList();
				}
			}

			@Override
			public RemoteFile createEmpty(String folderId, String name, Map<String, String> properties) {
				return put(folderId, name, properties, new byte[0]);
			}

			private RemoteFile put(String folderId, String name, Map<String, String> properties, byte[] content) {
				synchronized (FakeStore.this) {
					now = now.plusMillis(1);
					RemoteFile file = new RemoteFile("id%04d".formatted(nextId++), name, now, now, content.length, "", true, Map.copyOf(properties));
					files.put(file.id(), new Stored(file, account, content, folderId));
					return file;
				}
			}

			@Override
			public RemoteFile updateProperties(String fileId, Map<String, String> properties) throws IOException {
				synchronized (FakeStore.this) {
					Stored old = files.get(fileId);
					if (old == null) {
						throw new DriveException(404, "missing");
					}
					Map<String, String> merged = new HashMap<>(old.file().properties());
					merged.putAll(properties);
					RemoteFile f = old.file();
					RemoteFile file = new RemoteFile(f.id(), f.name(), f.created(), now, f.size(), "", f.ownedByMe(), merged);
					files.put(fileId, new Stored(file, old.owner(), old.content(), old.folder()));
					return file;
				}
			}

			@Override
			public RemoteFile upload(String folderId, String name, Path source, Map<String, String> properties, DoubleConsumer progress)
					throws IOException {
				uploadAttempts++;
				if (driveFull) {
					throw new DriveException(403, "full");
				}
				if (failUploads || failNextUploads-- > 0) {
					throw new IOException("offline");
				}
				RemoteFile file = put(folderId, name, properties, Files.readAllBytes(source));
				if (loseAnswer) {
					loseAnswer = false;
					throw new IOException("connection lost after sending");
				}
				return file;
			}

			@Override
			public void download(RemoteFile file, Path target, DoubleConsumer progress) throws IOException {
				Files.write(target, files.get(file.id()).content());
			}

			@Override
			public String createFolder(String parentId, String name, Map<String, String> properties) {
				return put(parentId, name, properties, new byte[0]).id();
			}

			@Override
			public void move(String fileId, String from, String to) throws IOException {
				synchronized (FakeStore.this) {
					Stored s = files.get(fileId);
					if (!movesAllowed && !s.owner().equals(account)) {
						throw new DriveException(403, "not the owner");
					}
					files.put(fileId, new Stored(s.file(), s.owner(), s.content(), to));
				}
			}

			@Override
			public void writeJson(String fileId, String json) {
				synchronized (FakeStore.this) {
					Stored s = files.get(fileId);
					files.put(fileId, new Stored(s.file(), s.owner(), json.getBytes(java.nio.charset.StandardCharsets.UTF_8), s.folder()));
				}
			}

			@Override
			public void placeWorldFolder(String folderId, String name) {
				if (failOrganizing) {
					throw new IllegalStateException("unexpected answer");
				}
				placedAs = name;
			}

			@Override
			public void delete(String fileId) throws IOException {
				synchronized (FakeStore.this) {
					Stored stored = files.get(fileId);
					if (stored != null && !stored.owner().equals(account)) {
						throw new DriveException(403, "not the owner");
					}
					files.remove(fileId);
				}
			}

			@Override
			public Instant serverTime() {
				return now;
			}
		};
	}

	private static RemoteFile withOwner(RemoteFile f, boolean mine) {
		return new RemoteFile(f.id(), f.name(), f.created(), f.modified(), f.size(), f.md5(), mine, f.properties());
	}

	/** Names of the world versions directly in the folder with this name, or in the world folder itself. */
	synchronized List<String> worldsIn(String folderName) {
		String id = files.values().stream().filter(s -> s.file().name().equals(folderName)).map(s -> s.file().id()).findFirst().orElse(folderName);
		return files.values().stream().filter(s -> s.folder().equals(id) && s.file().prop("shw").equals("world"))
				.map(s -> s.file().name()).toList();
	}

	synchronized String manifest() {
		return new String(files.values().stream().filter(s -> s.file().name().equals("manifest.json")).findFirst().orElseThrow().content(),
				java.nio.charset.StandardCharsets.UTF_8);
	}
}
