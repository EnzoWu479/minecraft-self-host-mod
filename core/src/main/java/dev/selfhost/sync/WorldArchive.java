package dev.selfhost.sync;

import dev.selfhost.Lang;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.UUID;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** File-level operations on world folders. */
public final class WorldArchive {
	private static final String LOCK_FILE = "session.lock";
	private static final String[] PLAYER_FOLDERS = {
			"players/data", "players/stats", "players/advancements", "playerdata", "stats", "advancements"};

	private WorldArchive() {
	}

	public static boolean isWorld(Path dir) {
		return Files.isRegularFile(dir.resolve("level.dat"));
	}

	public static void zip(Path world, Path target) throws IOException {
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(target))) {
			out.setLevel(Deflater.BEST_SPEED); // chunks are already compressed
			visitFiles(world, (file, relative) -> {
				out.putNextEntry(new ZipEntry(relative.toString().replace('\\', '/')));
				Files.copy(file, out);
				out.closeEntry();
			});
		}
	}

	public static void unzip(Path archive, Path target) throws IOException {
		Path root = target.toAbsolutePath().normalize();
		Files.createDirectories(root);
		try (InputStream raw = Files.newInputStream(archive); ZipInputStream in = new ZipInputStream(raw)) {
			ZipEntry entry;
			while ((entry = in.getNextEntry()) != null) {
				checkInterrupted();
				Path file = root.resolve(entry.getName()).normalize();
				if (!file.startsWith(root)) {
					throw new IOException(Lang.get("selfhostworlds.error.zip_path", entry.getName()));
				}
				if (entry.isDirectory()) {
					Files.createDirectories(file);
				} else {
					Files.createDirectories(file.getParent());
					try (OutputStream out = Files.newOutputStream(file)) {
						in.transferTo(out);
					}
				}
			}
		}
		if (!isWorld(root)) {
			throw new IOException(Lang.get("selfhostworlds.error.not_a_world"));
		}
	}

	public static void copy(Path from, Path to) throws IOException {
		visitFiles(from, (file, relative) -> {
			Path target = to.resolve(relative.toString());
			Files.createDirectories(target.getParent());
			Files.copy(file, target);
		});
	}

	/** Copies before deleting, so it also works across drives and never loses the source on failure. */
	public static void move(Path from, Path to) throws IOException {
		copy(from, to);
		delete(from);
	}

	public static void delete(Path dir) throws IOException {
		if (!Files.exists(dir)) {
			return;
		}
		Files.walkFileTree(dir, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
				Files.delete(file);
				return FileVisitResult.CONTINUE;
			}

			@Override
			public FileVisitResult postVisitDirectory(Path visited, IOException error) throws IOException {
				if (error != null) {
					throw error;
				}
				Files.delete(visited);
				return FileVisitResult.CONTINUE;
			}
		});
	}

	/**
	 * Shared worlds identify everyone by name-based UUID. Moves what a player had under their account's UUID
	 * to that one, so the world never holds the same person twice. When both exist the account's files are
	 * outdated; they go to a side folder instead of being deleted.
	 */
	public static void adoptPlayer(Path world, UUID account, UUID shared) throws IOException {
		if (account.equals(shared)) {
			return;
		}
		for (String folder : PLAYER_FOLDERS) {
			Path dir = world.resolve(folder);
			boolean known = Files.exists(dir.resolve(shared + ".dat")) || Files.exists(dir.resolve(shared + ".json"));
			for (String extension : new String[]{".dat", ".dat_old", ".json"}) {
				Path source = dir.resolve(account + extension);
				if (Files.isRegularFile(source)) {
					Path target = known ? world.resolve("selfhost-old-players").resolve(folder).resolve(account + extension)
							: dir.resolve(shared + extension);
					Files.createDirectories(target.getParent());
					Files.move(source, target, StandardCopyOption.REPLACE_EXISTING);
				}
			}
		}
	}

	private interface FileAction {
		void accept(Path file, Path relative) throws IOException;
	}

	private static void visitFiles(Path root, FileAction action) throws IOException {
		Files.walkFileTree(root, new SimpleFileVisitor<>() {
			@Override
			public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
				checkInterrupted();
				Path relative = root.relativize(file);
				if (attrs.isRegularFile() && !relative.toString().equals(LOCK_FILE)) {
					action.accept(file, relative);
				}
				return FileVisitResult.CONTINUE;
			}
		});
	}

	private static void checkInterrupted() throws IOException {
		if (Thread.currentThread().isInterrupted()) {
			throw new java.io.InterruptedIOException(Lang.get("selfhostworlds.error.cancelled"));
		}
	}
}
