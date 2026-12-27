package dev.selfhost;

import dev.selfhost.drive.RemoteFile;
import dev.selfhost.sync.Mailbox;
import dev.selfhost.sync.Message;
import dev.selfhost.sync.WorldEntry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MailboxTest {
	private final FakeStore drive = new FakeStore();
	private final WorldEntry world = new WorldEntry();
	private final Mailbox ana = new Mailbox(drive.as("Ana"), "Ana");
	private final Mailbox bia = new Mailbox(drive.as("Bia"), "Bia");
	private final Mailbox caio = new Mailbox(drive.as("Caio"), "Caio");

	@BeforeEach
	void setUp() {
		world.folderId = "folder";
	}

	private List<RemoteFile> stored() throws Exception {
		String folder = drive.as("Ana").list("folder").stream().filter(f -> f.prop("shw").equals("messages")).findFirst().orElseThrow().id();
		return drive.as("Ana").list(folder);
	}

	@Test
	void messageWaitsForItsRecipientAndNobodyElse() throws Exception {
		ana.send(world, "bia", "deixei ferro no baú");
		assertEquals(List.of("deixei ferro no baú"), bia.unread(world).stream().map(Message::text).toList());
		assertEquals(List.of(), ana.unread(world));
		assertEquals(List.of(), caio.open(world).messages());

		Message sent = ana.open(world).messages().getFirst();
		assertFalse(sent.read());
		bia.markRead(bia.unread(world).getFirst());
		assertEquals(List.of(), bia.unread(world));
		assertTrue(ana.open(world).messages().getFirst().read(), "the sender sees that it was read");
		assertEquals(1, bia.open(world).messages().size());
	}

	@Test
	void newestComesFirstAndPlayersAreKnown() throws Exception {
		drive.as("Caio").createEmpty("folder", "mundo", Map.of("shw", "world", "host", "Caio"));
		ana.send(world, "Bia", "um");
		bia.send(world, "Ana", "dois");
		Mailbox.Contents contents = ana.open(world);
		assertEquals(List.of("dois", "um"), contents.messages().stream().map(Message::text).toList());
		assertEquals(List.of("Bia", "Caio"), contents.players());
	}

	@Test
	void longTextFitsInDriveProperties() throws Exception {
		for (String text : List.of("a".repeat(Mailbox.MAX_TEXT), "é€".repeat(Mailbox.MAX_TEXT / 2), "a" + "😀".repeat(249))) {
			ana.send(world, "Bia", text);
			assertEquals(text, bia.unread(world).getFirst().text());
		}
		for (RemoteFile file : stored()) {
			assertTrue(file.properties().size() <= 30, "Drive accepts 30 properties");
			file.properties().forEach((k, v) -> assertTrue((k + v).getBytes(StandardCharsets.UTF_8).length <= 124));
		}
	}

	@Test
	void messagesInDuplicateFoldersAreNotLost() throws Exception {
		ana.send(world, "Bia", "um");
		String other = drive.as("Caio").createFolder("folder", "mensagens", Map.of("shw", "messages"));
		drive.as("Caio").createEmpty(other, "mensagem", Map.of("shw", "message", "from", "Caio", "to", "Bia", "t00", "dois"));
		assertEquals(2, bia.unread(world).size());
	}

	@Test
	void deletingHidesForBothAndTheSenderCleansUp() throws Exception {
		ana.send(world, "Bia", "oi");
		bia.delete(bia.unread(world).getFirst());
		assertEquals(List.of(), bia.open(world).messages());
		assertEquals(List.of(), bia.unread(world));
		assertEquals(1, stored().size(), "only the owner may delete the file");
		assertEquals(List.of(), ana.open(world).messages());
		assertEquals(0, stored().size());

		ana.send(world, "Bia", "engano");
		Message mistake = ana.open(world).messages().getFirst();
		ana.delete(mistake);
		assertEquals(0, stored().size());
		bia.delete(mistake); // already gone
	}

	@Test
	void rejectsNamesNoPlayerCanHave() {
		assertThrows(IOException.class, () -> ana.send(world, "a b", "oi"));
		assertThrows(IOException.class, () -> ana.send(world, "x".repeat(17), "oi"));
	}
}
