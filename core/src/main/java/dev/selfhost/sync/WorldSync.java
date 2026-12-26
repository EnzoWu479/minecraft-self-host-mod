package dev.selfhost.sync;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.selfhost.drive.DriveException;
import dev.selfhost.drive.RemoteFile;
import dev.selfhost.drive.RemoteStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * Decides who may open a world and keeps the newest copy on Drive.
 *
 * <p>Drive has no atomic lock, so everyone who wants the world creates a lease file, waits for the
 * others' files to become visible, and the oldest live one wins. As a second barrier, an upload is
 * refused when somebody else uploaded since the world was downloaded, so progress is never overwritten.
 */
public final class WorldSync {
	public static final Duration HEARTBEAT = Duration.ofSeconds(30);
	static final Duration STALE_AFTER = Duration.ofSeconds(150);
	private static final int KEPT_DRIVE_BACKUPS = 3;
	private static final int RETRIES = 3;
	private static final int KEPT_BACKUPS = 5;
	private static final Logger LOGGER = LoggerFactory.getLogger("Self-Host Worlds");
	private static final Comparator<RemoteFile> OLDEST_FIRST =
			Comparator.comparing(RemoteFile::created).thenComparing(RemoteFile::id);

	public enum Availability {FREE, STARTING, ONLINE, SAVING, STALE}

	/** @param latest newest world on Drive, or null when none was uploaded */
	public record Status(Availability availability, Lease lease, RemoteFile latest) {
	}

	/** Who is opening the world, and with which game. */
	public record Player(String name, String device, String version, int dataVersion) {
	}

	/** Somebody else uploaded a newer world; the local copy was kept aside. */
	public static final class ConflictException extends IOException {
		ConflictException(Path copy) {
			super("Outra pessoa enviou uma versão mais nova deste mundo. O seu progresso não foi enviado, "
					+ "mas ficou guardado no Um jogador como \"" + copy.getFileName() + "\".");
		}
	}

	private final RemoteStore remote;
	private final LocalStore local;
	private final Player me;
	private final Path conflictDir;
	private final Path backupDir;
	private final Duration settle;

	public WorldSync(RemoteStore remote, LocalStore local, Player me, Path conflictDir, Path backupDir, Duration settle) {
		this.remote = remote;
		this.local = local;
		this.me = me;
		this.conflictDir = conflictDir;
		this.backupDir = backupDir;
		this.settle = settle;
	}

	public Status inspect(WorldEntry entry) throws IOException, InterruptedException {
		List<RemoteFile> files = remote.list(entry.folderId);
		RemoteFile latest = latest(files);
		List<Lease> open = openLeases(files).stream().filter(l -> !isLeftover(l)).toList();

		for (Lease lease : open) {
			if (isLive(lease)) {
				return new Status(switch (lease.state()) {
					case Lease.ONLINE -> Availability.ONLINE;
					case Lease.SAVING -> Availability.SAVING;
					default -> Availability.STARTING;
				}, lease, latest);
			}
		}
		// Someone who vanished while still downloading never touched the world.
		return open.stream().filter(l -> !l.state().equals(Lease.STARTING)).findFirst()
				.map(l -> new Status(Availability.STALE, l, latest))
				.orElse(new Status(Availability.FREE, null, latest));
	}

	/** The version the world was saved in when opening it here would convert it to a newer one, else null. */
	public String olderVersion(Status status) {
		long saved = status.latest() == null ? 0 : number(status.latest().prop("dv"));
		return saved > 0 && saved < me.dataVersion() ? status.latest().prop("mc") : null;
	}

	/** Tries to become the host. Returns null when somebody else got there first. */
	public Lease acquire(WorldEntry entry) throws IOException, InterruptedException {
		Lease mine = new Lease(remote.createEmpty(entry.folderId, "sessao-" + UUID.randomUUID() + ".lease", Map.of(
				"shw", Lease.KIND, "state", Lease.STARTING, "host", me.name(), "device", me.device(), "mc", me.version())));
		try {
			Thread.sleep(settle);
			List<Lease> open = openLeases(remote.list(entry.folderId));
			for (Lease lease : open) {
				if (!lease.id().equals(mine.id()) && !isLeftover(lease) && isLive(lease)
						&& OLDEST_FIRST.compare(lease.file(), mine.file()) < 0) {
					close(mine);
					return null;
				}
			}
			for (Lease lease : open) {
				if (!lease.id().equals(mine.id()) && (isLeftover(lease) || !isLive(lease))) {
					close(lease);
				}
			}
			return mine;
		} catch (IOException | InterruptedException | RuntimeException e) {
			closeQuietly(mine);
			throw e;
		}
	}

	/** Makes the local copy match Drive, or keeps it when it is the newer one. Returns a notice or null. */
	public String prepare(WorldEntry entry, Progress progress) throws IOException, InterruptedException {
		RemoteFile latest = latest(remote.list(entry.folderId));
		Path world = local.worldDir(entry);

		if (Objects.equals(entry.baseFileId, latest == null ? null : latest.id()) && WorldArchive.isWorld(world)) {
			return null;
		}
		if (latest == null) {
			throw new IOException("Este mundo ainda não foi enviado ao Drive. Peça a quem o criou para abrir o mod e enviar.");
		}
		if (number(latest.prop("dv")) > me.dataVersion()) {
			throw new IOException("Este mundo foi salvo no Minecraft " + latest.prop("mc") + " e você está no "
					+ me.version() + ". Atualize o jogo para abrir.");
		}

		Path archive = Files.createTempFile(local.tempDir(), "download", ".zip");
		Path extracted = Files.createTempDirectory(local.tempDir(), "world");
		try {
			remote.download(latest, archive, f -> progress.update("Baixando o mundo…", f));
			progress.update("Preparando o mundo…", -1);
			WorldArchive.unzip(archive, extracted);

			String notice = null;
			if (entry.dirty && WorldArchive.isWorld(world)) {
				notice = "O mundo do Drive é mais novo. Seu progresso não enviado ficou no Um jogador como \""
						+ setAside(entry).getFileName() + "\".";
			}
			WorldArchive.delete(world);
			Files.move(extracted, world);
			local.update(entry, () -> {
				entry.baseFileId = latest.id();
				entry.baseGeneration = number(latest.prop("gen"));
				entry.dirty = false;
			});
			return notice;
		} finally {
			Files.deleteIfExists(archive);
			WorldArchive.delete(extracted);
		}
	}

	public Lease goOnline(Lease lease, List<String> addresses, int port) throws IOException, InterruptedException {
		return new Lease(remote.updateProperties(lease.id(), Map.of("state", Lease.ONLINE,
				"ips", String.join(",", addresses.subList(0, Math.min(4, addresses.size()))), "port", Integer.toString(port))));
	}

	/** Tells the others this host is alive. Returns false when somebody took the world over. */
	public boolean heartbeat(Lease lease) throws IOException, InterruptedException {
		RemoteFile file = remote.updateProperties(lease.id(), Map.of("beat", Long.toString(remote.serverTime().getEpochSecond())));
		return !file.prop("state").equals(Lease.CLOSED);
	}

	/**
	 * Backs the local copy up on this PC, then uploads it as the newest version.
	 * The caller must hold the lease and closes it afterwards.
	 */
	public void upload(WorldEntry entry, Lease lease, Progress progress) throws IOException, InterruptedException {
		Path archive = Files.createTempFile(local.tempDir(), "upload", ".zip");
		try {
			progress.update("Criando o backup…", -1);
			WorldArchive.zip(local.worldDir(entry), archive);
			backup(entry, archive); // before touching the network, so it exists even when offline
			String uploadId = UUID.randomUUID().toString();
			withRetries(progress, () -> {
				upload(entry, lease, archive, uploadId, progress);
				return null;
			});
		} finally {
			Files.deleteIfExists(archive);
		}
		try {
			organize(entry);
		} catch (IOException | RuntimeException e) {
			// The world is safely uploaded, so nothing here may look like a failed save; the next upload tidies up again.
			LOGGER.warn("Could not organize the Drive folder of {}", entry.name, e);
		}
	}

	private void upload(WorldEntry entry, Lease lease, Path archive, String uploadId, Progress progress) throws IOException, InterruptedException {
		progress.update("Conferindo o Drive…", -1);
		remote.updateProperties(lease.id(), Map.of("state", Lease.SAVING));
		RemoteFile latest = latest(remote.list(entry.folderId));

		long generation = entry.baseGeneration + 1;
		if (latest != null && latest.prop("upload").equals(uploadId)) {
			// The previous attempt did arrive; only its answer was lost.
			markUploaded(entry, latest, generation);
			return;
		}
		if (!Objects.equals(entry.baseFileId, latest == null ? null : latest.id())) {
			Path copy = setAside(entry);
			local.update(entry, () -> {
				entry.baseFileId = null;
				entry.baseGeneration = 0;
				entry.dirty = false;
			});
			throw new ConflictException(copy);
		}

		RemoteFile uploaded = remote.upload(entry.folderId, "mundo-%05d.zip".formatted(generation), archive, Map.of(
				"shw", "world", "gen", Long.toString(generation), "host", me.name(), "upload", uploadId,
				"mc", me.version(), "dv", Integer.toString(me.dataVersion())),
				f -> progress.update("Enviando o mundo ao Drive…", f));
		markUploaded(entry, uploaded, generation);
	}

	private void markUploaded(WorldEntry entry, RemoteFile uploaded, long generation) throws IOException {
		local.update(entry, () -> {
			entry.baseFileId = uploaded.id();
			entry.baseGeneration = generation;
			entry.dirty = false;
		});
	}

	public interface Attempt<T> {
		T run() throws IOException, InterruptedException;
	}

	/** Tries again up to three times, waiting longer each time, unless trying again cannot help. */
	public <T> T withRetries(Progress progress, Attempt<T> work) throws IOException, InterruptedException {
		for (int retry = 1; ; retry++) {
			try {
				return work.run();
			} catch (IOException e) {
				if (retry > RETRIES || !mayPass(e)) {
					throw e;
				}
				LOGGER.warn("Attempt failed, retry {} of {}", retry, RETRIES, e);
				progress.update("Falhou. Tentando de novo (" + retry + " de " + RETRIES + ")…", -1);
				Thread.sleep(settle.multipliedBy(1L << (retry - 1))); // 4, 8 and 16 seconds in the game
			}
		}
	}

	private static boolean mayPass(IOException e) {
		if (e instanceof DriveException drive) { // no access, full Drive, expired login...
			return drive.status() >= 500 || drive.status() == 408 || drive.status() == 429;
		}
		return !(e instanceof ConflictException) && !(e instanceof InterruptedIOException);
	}

	/** Keeps the newest few backups of each world. A failed backup must not stop the upload. */
	private void backup(WorldEntry entry, Path archive) {
		// The id keeps worlds with the same name apart.
		Path dir = backupDir.resolve("selfhost").resolve(safeName(entry) + " " + entry.folderId);
		Path partial = dir.resolve("backup.part");
		try {
			Files.createDirectories(dir);
			Files.copy(archive, partial, StandardCopyOption.REPLACE_EXISTING);
			String time = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS"));
			Files.move(partial, dir.resolve(time + ".zip"));

			List<Path> backups;
			try (Stream<Path> files = Files.list(dir)) {
				backups = files.filter(f -> f.getFileName().toString().endsWith(".zip")).sorted(Comparator.reverseOrder()).toList();
			}
			for (Path old : backups.subList(Math.min(KEPT_BACKUPS, backups.size()), backups.size())) {
				Files.delete(old);
			}
		} catch (IOException e) {
			LOGGER.error("Could not back up {}", entry.name, e);
		}
	}

	private static String safeName(WorldEntry entry) {
		return entry.name.replaceAll("[^\\p{L}\\p{N} _-]", "_").strip();
	}

	public void close(Lease lease) throws IOException, InterruptedException {
		remote.updateProperties(lease.id(), Map.of("state", Lease.CLOSED));
		if (lease.device().equals(me.device())) {
			try {
				remote.delete(lease.id());
			} catch (DriveException e) {
				// Closed is enough; the leftover file is tiny.
			}
		}
	}

	/** For cleanup after a failure or cancellation, when the thread may already be interrupted. */
	public void closeQuietly(Lease lease) {
		boolean interrupted = Thread.interrupted();
		try {
			close(lease);
		} catch (IOException | InterruptedException e) {
			// It expires on its own.
		}
		if (interrupted) {
			Thread.currentThread().interrupt();
		}
	}

	private Path setAside(WorldEntry entry) throws IOException {
		String base = safeName(entry) + " (não enviado)";
		Path target = conflictDir.resolve(base);
		for (int i = 2; Files.exists(target); i++) {
			target = conflictDir.resolve(base + " " + i);
		}
		WorldArchive.move(local.worldDir(entry), target);
		return target;
	}

	/**
	 * Leaves only the current version in the world folder, older ones in backup/, and describes it all in
	 * manifest.json. The manifest is for people: the newest file in the folder is what decides the current
	 * version, so a manifest that failed to update can never make anyone open the wrong world.
	 */
	private void organize(WorldEntry entry) throws IOException, InterruptedException {
		List<RemoteFile> files = remote.list(entry.folderId);
		RemoteFile current = latest(files);
		RemoteFile manifest = ofKind(files, "manifest");
		RemoteFile backupFolder = ofKind(files, "backup");

		if (entry.id == null) {
			String id = manifest != null && !manifest.prop("id").isEmpty() ? manifest.prop("id") : hash(entry.folderId);
			remote.placeWorldFolder(entry.folderId, id);
			local.update(entry, () -> entry.id = id);
		}

		String backupId = backupFolder != null ? backupFolder.id()
				: remote.createFolder(entry.folderId, "backup", Map.of("shw", "backup"));
		for (RemoteFile old : files) {
			if (isWorld(old) && !old.id().equals(current.id())) {
				try {
					remote.move(old.id(), entry.folderId, backupId);
				} catch (DriveException e) {
					LOGGER.warn("Could not move {} to the backup folder", old.name(), e);
				}
			}
		}

		// By date, not by generation: restoring an old version by hand makes generations repeat.
		List<RemoteFile> backups = new ArrayList<>(remote.list(backupId).stream().filter(WorldSync::isWorld)
				.sorted(OLDEST_FIRST.reversed()).toList());
		for (RemoteFile old : List.copyOf(backups.subList(Math.min(KEPT_DRIVE_BACKUPS, backups.size()), backups.size()))) {
			if (old.ownedByMe()) { // Drive only lets the owner delete, so each host cleans up their own
				remote.delete(old.id());
				backups.remove(old);
			}
		}

		String manifestId = manifest != null ? manifest.id()
				: remote.createEmpty(entry.folderId, "manifest.json", Map.of("shw", "manifest", "id", entry.id)).id();
		remote.writeJson(manifestId, manifest(entry, current, backups));
	}

	private static String manifest(WorldEntry entry, RemoteFile current, List<RemoteFile> backups) {
		JsonObject json = new JsonObject();
		json.addProperty("format", 1);
		json.addProperty("id", entry.id);
		json.addProperty("name", entry.name);
		json.add("current", describe(current));
		JsonArray list = new JsonArray();
		backups.forEach(b -> list.add(describe(b)));
		json.add("backups", list);
		return new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(json);
	}

	private static JsonObject describe(RemoteFile file) {
		JsonObject json = new JsonObject();
		json.addProperty("file", file.name());
		json.addProperty("fileId", file.id());
		json.addProperty("version", number(file.prop("gen")));
		json.addProperty("savedAt", file.created().toString());
		json.addProperty("savedBy", file.prop("host"));
		json.addProperty("minecraft", file.prop("mc"));
		json.addProperty("bytes", file.size());
		return json;
	}

	/** A new, unique world id. */
	public static String newId() {
		return hash(UUID.randomUUID().toString());
	}

	private static String hash(String text) {
		try {
			byte[] digest = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
			return HexFormat.of().formatHex(digest, 0, 16);
		} catch (NoSuchAlgorithmException e) {
			throw new IllegalStateException(e);
		}
	}

	private static RemoteFile ofKind(List<RemoteFile> files, String kind) {
		return files.stream().filter(f -> f.prop("shw").equals(kind)).min(OLDEST_FIRST).orElse(null);
	}

	private static final Comparator<RemoteFile> NEWEST_WORLD_FIRST =
			Comparator.<RemoteFile>comparingLong(f -> number(f.prop("gen"))).reversed().thenComparing(OLDEST_FIRST);

	private static boolean isWorld(RemoteFile file) {
		return file.prop("shw").equals("world");
	}

	private static RemoteFile latest(List<RemoteFile> files) {
		return files.stream().filter(WorldSync::isWorld).min(NEWEST_WORLD_FIRST).orElse(null);
	}

	private static List<Lease> openLeases(List<RemoteFile> files) {
		return files.stream().filter(f -> f.prop("shw").equals(Lease.KIND)).sorted(OLDEST_FIRST).map(Lease::new)
				.filter(l -> !l.state().equals(Lease.CLOSED)).toList();
	}

	private boolean isLive(Lease lease) {
		return lease.file().modified().plus(STALE_AFTER).isAfter(remote.serverTime());
	}

	/** Left behind by this same PC when the game crashed. */
	private boolean isLeftover(Lease lease) {
		return lease.device().equals(me.device()) && local.holdsDevice();
	}

	private static long number(String text) {
		try {
			return Long.parseLong(text);
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
