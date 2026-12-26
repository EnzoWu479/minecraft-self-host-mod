package dev.selfhost;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.selfhost.sync.InviteCode;
import dev.selfhost.sync.Lease;
import dev.selfhost.sync.LocalStore;
import dev.selfhost.sync.WorldArchive;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import dev.selfhost.sync.WorldSync.Availability;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class WorldSyncTest {
	@TempDir
	Path temp;
	FakeStore drive;
	Pc ana;
	Pc bia;

	final class Pc {
		final LocalStore local;
		final WorldEntry entry = new WorldEntry();
		final Path saves;
		final String name;
		WorldSync sync;

		Pc(String name, int dataVersion) throws IOException {
			this.name = name;
			local = new LocalStore(temp.resolve(name));
			saves = Files.createDirectories(temp.resolve(name + "-saves"));
			entry.folderId = "folder";
			entry.name = "Vila";
			local.add(entry);
			sync = new WorldSync(drive.as(name), local, new WorldSync.Player(name, local.deviceId(), "26.4.1", dataVersion),
					saves, temp.resolve(name + "-backups"), Duration.ofMillis(60));
		}

		void write(String content) throws IOException {
			Files.createDirectories(local.worldDir(entry));
			Files.writeString(local.worldDir(entry).resolve("level.dat"), content);
			local.update(entry, () -> entry.dirty = true);
		}

		String read() throws IOException {
			return Files.readString(local.worldDir(entry).resolve("level.dat"));
		}

		Lease open() throws Exception {
			Lease lease = sync.acquire(entry);
			assertNotNull(lease);
			sync.prepare(entry, (t, f) -> { });
			return lease;
		}

		void save(Lease lease) throws Exception {
			sync.upload(entry, lease, (t, f) -> { });
			sync.close(lease);
		}

		Availability status() throws Exception {
			return sync.inspect(entry).availability();
		}
	}

	@BeforeEach
	void setUp() throws Exception {
		drive = new FakeStore();
		ana = new Pc("Ana", 100);
		bia = new Pc("Bia", 100);
		ana.write("v1");
		ana.save(ana.sync.acquire(ana.entry));
	}

	@Test
	void worldTravelsBetweenHosts() throws Exception {
		Lease lease = bia.open();
		assertEquals("v1", bia.read());
		bia.write("v2");
		bia.save(lease);
		assertEquals(Availability.FREE, ana.status());
		ana.open();
		assertEquals("v2", ana.read());
	}

	@Test
	void friendSeesWhereToConnect() throws Exception {
		Lease lease = ana.open();
		assertEquals(Availability.STARTING, bia.status());
		ana.sync.goOnline(lease, List.of("26.1.2.3", "192.168.0.2"), 25565);
		WorldSync.Status status = bia.sync.inspect(bia.entry);
		assertEquals(Availability.ONLINE, status.availability());
		assertEquals("Ana", status.lease().host());
		assertEquals(List.of("26.1.2.3", "192.168.0.2"), status.lease().addresses());
		assertEquals(25565, status.lease().port());
		assertNull(bia.sync.acquire(bia.entry));
		assertEquals(Availability.ONLINE, bia.status());
	}

	@Test
	void onlyOneWinsWhenBothOpenTogether() throws Exception {
		try (var pool = Executors.newFixedThreadPool(2)) {
			for (int i = 0; i < 15; i++) {
				List<Future<Lease>> results = pool.invokeAll(List.<Callable<Lease>>of(
						() -> ana.sync.acquire(ana.entry), () -> bia.sync.acquire(bia.entry)));
				Lease a = results.get(0).get();
				Lease b = results.get(1).get();
				assertTrue((a == null) != (b == null), "exactly one host");
				(a != null ? ana : bia).sync.close(a != null ? a : b);
			}
		}
	}

	@Test
	void crashedHostIsReportedAndKeepsProgress() throws Exception {
		Lease lease = ana.open();
		ana.sync.goOnline(lease, List.of(), 1);
		ana.write("unsent");
		drive.now = drive.now.plusSeconds(100);
		assertTrue(ana.sync.heartbeat(lease));
		drive.now = drive.now.plusSeconds(100);
		assertEquals(Availability.ONLINE, bia.status());
		drive.now = drive.now.plusSeconds(100);
		assertEquals(Availability.STALE, bia.status());

		// Ana comes back first: nothing was lost.
		assertEquals(Availability.FREE, ana.status());
		Lease again = ana.open();
		assertEquals("unsent", ana.read());
		ana.save(again);
		bia.open();
		assertEquals("unsent", bia.read());
	}

	@Test
	void takeoverNeverOverwritesEitherSide() throws Exception {
		Lease old = ana.open();
		ana.sync.goOnline(old, List.of(), 1);
		ana.write("ana");
		drive.now = drive.now.plusSeconds(300);
		Lease lease = bia.open();
		assertFalse(ana.sync.heartbeat(old));
		bia.write("bia");
		bia.save(lease);

		assertThrows(WorldSync.ConflictException.class, () -> ana.sync.upload(ana.entry, old, (t, f) -> { }));
		assertEquals("ana", Files.readString(ana.saves.resolve(Lang.get("selfhostworlds.sync.unsent_copy", "Vila")).resolve("level.dat")));
		ana.open();
		assertEquals("bia", ana.read());
	}

	@Test
	void unsentProgressIsSetAsideWhenDriveMovedOn() throws Exception {
		ana.write("ana");
		Lease lease = bia.open();
		bia.write("bia");
		bia.save(lease);
		ana.sync.acquire(ana.entry);
		assertNotNull(ana.sync.prepare(ana.entry, (t, f) -> { }));
		assertEquals("bia", ana.read());
		assertEquals("ana", Files.readString(ana.saves.resolve(Lang.get("selfhostworlds.sync.unsent_copy", "Vila")).resolve("level.dat")));
	}

	@Test
	void failedUploadCanBeRetried() throws Exception {
		Lease lease = ana.open();
		ana.write("v2");
		drive.failUploads = true;
		assertThrows(IOException.class, () -> ana.sync.upload(ana.entry, lease, (t, f) -> { }));
		assertTrue(ana.entry.dirty);
		drive.failUploads = false;
		ana.save(ana.open());
		bia.open();
		assertEquals("v2", bia.read());
	}

	@Test
	void uploadIsRetriedThreeTimes() throws Exception {
		drive.uploadAttempts = 0;
		drive.failNextUploads = 3;
		Lease lease = ana.open();
		ana.write("v2");
		ana.save(lease);
		assertEquals(4, drive.uploadAttempts);

		drive.uploadAttempts = 0;
		drive.failUploads = true;
		Lease again = ana.open();
		ana.write("v3");
		assertThrows(IOException.class, () -> ana.sync.upload(ana.entry, again, (t, f) -> { }));
		assertEquals(4, drive.uploadAttempts);
	}

	@Test
	void fullDriveIsNotRetried() throws Exception {
		Lease lease = ana.open();
		ana.write("v2");
		drive.uploadAttempts = 0;
		drive.driveFull = true;
		assertThrows(IOException.class, () -> ana.sync.upload(ana.entry, lease, (t, f) -> { }));
		assertEquals(1, drive.uploadAttempts);
	}

	@Test
	void lostAnswerIsNotMistakenForSomebodyElsesUpload() throws Exception {
		Lease lease = ana.open();
		ana.write("v2");
		drive.uploadAttempts = 0;
		drive.loseAnswer = true;
		ana.save(lease);
		assertEquals(1, drive.uploadAttempts);
		assertFalse(ana.entry.dirty);
		bia.open();
		assertEquals("v2", bia.read());
	}

	@Test
	void keepsCurrentVersionApartFromRecentBackups() throws Exception {
		for (int i = 0; i < 6; i++) {
			ana.write("v" + i);
			ana.save(ana.sync.acquire(ana.entry));
		}
		assertEquals(List.of("mundo-00007.zip"), drive.worldsIn("folder"));
		assertEquals(List.of("mundo-00004.zip", "mundo-00005.zip", "mundo-00006.zip"), drive.worldsIn("backup"));

		JsonObject manifest = JsonParser.parseString(drive.manifest()).getAsJsonObject();
		assertEquals("Vila", manifest.get("name").getAsString());
		assertEquals(ana.entry.id, manifest.get("id").getAsString());
		assertEquals("mundo-00007.zip", manifest.getAsJsonObject("current").get("file").getAsString());
		assertEquals(3, manifest.getAsJsonArray("backups").size());
	}

	@Test
	void worldFromBeforeHashesIsRenamedAndFriendsAgreeOnTheId() throws Exception {
		assertTrue(ana.entry.id.matches("[0-9a-f]{32}"));
		assertEquals(ana.entry.id, drive.placedAs);
		Lease lease = bia.open();
		bia.write("v2");
		bia.save(lease);
		assertEquals(ana.entry.id, bia.entry.id);
	}

	@Test
	void troubleTidyingTheFolderDoesNotFailTheSave() throws Exception {
		drive.failOrganizing = true;
		Lease lease = bia.open();
		bia.write("v2");
		bia.save(lease);
		assertFalse(bia.entry.dirty);
		assertEquals(Availability.FREE, ana.status());
		ana.open();
		assertEquals("v2", ana.read());
	}

	@Test
	void newestWorldWinsEvenIfDriveRefusesToMoveOldOnes() throws Exception {
		drive.movesAllowed = false;
		Lease lease = bia.open();
		bia.write("v2");
		bia.save(lease);
		assertEquals(2, drive.worldsIn("folder").size());
		ana.save(ana.open());
		assertEquals("v2", ana.read());
	}

	private List<Path> backups(Pc pc) throws IOException {
		try (var files = Files.walk(temp.resolve(pc.name + "-backups"))) {
			return files.filter(Files::isRegularFile).sorted().toList();
		}
	}

	@Test
	void backsUpOnThisPcEvenWhenTheUploadFails() throws Exception {
		Lease lease = ana.open();
		ana.write("precious");
		drive.failUploads = true;
		assertThrows(IOException.class, () -> ana.sync.upload(ana.entry, lease, (t, f) -> { }));
		WorldArchive.unzip(backups(ana).getLast(), temp.resolve("restored"));
		assertEquals("precious", Files.readString(temp.resolve("restored/level.dat")));
	}

	@Test
	void keepsTheNewestFiveBackups() throws Exception {
		for (int i = 0; i < 8; i++) {
			ana.write("v" + i);
			ana.save(ana.sync.acquire(ana.entry));
		}
		assertEquals(5, backups(ana).size());
		WorldArchive.unzip(backups(ana).getLast(), temp.resolve("restored"));
		assertEquals("v7", Files.readString(temp.resolve("restored/level.dat")));
	}

	@Test
	void olderGameCannotOpenNewerWorld() throws Exception {
		Pc old = new Pc("Caio", 99);
		assertThrows(IOException.class, () -> old.sync.prepare(old.entry, (t, f) -> { }));
	}

	@Test
	void warnsBeforeConvertingToANewerVersion() throws Exception {
		Pc newer = new Pc("Caio", 101);
		assertEquals("26.4.1", newer.sync.olderVersion(newer.sync.inspect(newer.entry)));
		assertNull(bia.sync.olderVersion(bia.sync.inspect(bia.entry)));
	}

	@Test
	void rejectsZipThatEscapesTheFolder() throws Exception {
		Path zip = temp.resolve("evil.zip");
		try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(zip))) {
			out.putNextEntry(new ZipEntry("../evil.txt"));
			out.write(1);
		}
		assertThrows(IOException.class, () -> WorldArchive.unzip(zip, temp.resolve("target")));
		assertFalse(Files.exists(temp.resolve("evil.txt")));
	}

	@Test
	void adoptsSingleplayerInventory() throws Exception {
		UUID from = UUID.randomUUID();
		UUID to = UUID.randomUUID();
		Path data = Files.createDirectories(temp.resolve("w/players/data"));
		Files.writeString(data.resolve(from + ".dat"), "inventory");
		WorldArchive.adoptPlayer(temp.resolve("w"), from, to);
		assertEquals("inventory", Files.readString(data.resolve(to + ".dat")));
		assertFalse(Files.exists(data.resolve(from + ".dat")), "the same person must not exist twice");

		Files.writeString(data.resolve(from + ".dat"), "outdated");
		WorldArchive.adoptPlayer(temp.resolve("w"), from, to);
		assertEquals("inventory", Files.readString(data.resolve(to + ".dat")));
		assertFalse(Files.exists(data.resolve(from + ".dat")));
		assertEquals("outdated", Files.readString(temp.resolve("w/selfhost-old-players/players/data/" + from + ".dat")));
	}

	@Test
	void inviteCodeRoundTripAndValidation() {
		WorldEntry entry = new WorldEntry();
		entry.folderId = "1AbC_def-456789";
		entry.name = "Vila São João";
		entry.clientId = "id";
		entry.clientSecret = "secret";
		WorldEntry read = InviteCode.decode("  " + InviteCode.encode(entry) + "\n");
		assertEquals(entry.name, read.name);
		assertEquals(entry.folderId, read.folderId);
		entry.folderId = "../../../evil/path";
		assertNull(InviteCode.decode(InviteCode.encode(entry)));
		assertNull(InviteCode.decode("SHW1-???"));
		assertNull(InviteCode.decode("oi"));
	}
}
