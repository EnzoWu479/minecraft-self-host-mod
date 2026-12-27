package dev.selfhost.sync;

import dev.selfhost.Lang;
import dev.selfhost.drive.DriveException;
import dev.selfhost.drive.RemoteFile;
import dev.selfhost.drive.RemoteStore;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

/**
 * Messages between the players of a world, kept in its Drive folder so that nobody has to be playing.
 *
 * <p>Each message is an empty file with everything in its properties: it appears complete or not at all,
 * and one request lists them all.
 */
public final class Mailbox {
	public static final int MAX_TEXT = 500;
	public static final int MAX_NAME = 16;
	private static final String FOLDER = "messages";
	private static final String KIND = "message";
	/** Drive accepts 124 bytes for a property's key and value together; the keys here have 3. */
	private static final int CHUNK_BYTES = 120;

	/**
	 * @param messages those this player sent or received, newest first
	 * @param players  names of the other people seen in this world
	 */
	public record Contents(List<Message> messages, List<String> players) {
	}

	private final RemoteStore remote;
	private final String me;

	public Mailbox(RemoteStore remote, String me) {
		this.remote = remote;
		this.me = me;
	}

	public boolean isForMe(Message message) {
		return message.to().equalsIgnoreCase(me);
	}

	public Contents open(WorldEntry entry) throws IOException, InterruptedException {
		List<RemoteFile> world = remote.list(entry.folderId);
		List<RemoteFile> files = messageFiles(world);
		TreeSet<String> players = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
		world.forEach(f -> players.add(f.prop("host")));
		List<Message> mine = new ArrayList<>();
		for (RemoteFile file : files) {
			players.add(file.prop("from"));
			if (!file.prop("gone").isEmpty()) {
				if (file.ownedByMe()) { // Drive only lets the owner delete, so the sender finishes what the recipient asked
					deleteQuietly(file);
				}
				continue;
			}
			Message message = parse(file);
			if (isForMe(message) || message.from().equalsIgnoreCase(me)) {
				mine.add(message);
			}
		}
		players.remove("");
		players.remove(me);
		mine.sort(Comparator.comparing(Message::sent).thenComparing(Message::id).reversed());
		return new Contents(List.copyOf(mine), List.copyOf(players));
	}

	/** The messages this player has not read yet, newest first. */
	public List<Message> unread(WorldEntry entry) throws IOException, InterruptedException {
		return messageFiles(remote.list(entry.folderId)).stream().filter(f -> f.prop("gone").isEmpty()).map(Mailbox::parse)
				.filter(m -> isForMe(m) && !m.read()).sorted(Comparator.comparing(Message::sent).reversed()).toList();
	}

	public void send(WorldEntry entry, String to, String text) throws IOException, InterruptedException {
		if (to.isBlank() || to.length() > MAX_NAME || to.contains(" ")) {
			throw new IOException(Lang.get("selfhostworlds.messages.bad_name"));
		}
		if (text.isBlank() || text.length() > MAX_TEXT) {
			throw new IllegalArgumentException("Message with " + text.length() + " characters");
		}
		List<RemoteFile> folders = folders(remote.list(entry.folderId));
		String folder = folders.isEmpty() ? remote.createFolder(entry.folderId, "mensagens", Map.of("shw", FOLDER))
				: folders.getFirst().id();

		Map<String, String> properties = new HashMap<>(Map.of("shw", KIND, "from", me, "to", to));
		List<String> chunks = split(text);
		for (int i = 0; i < chunks.size(); i++) {
			properties.put("t%02d".formatted(i), chunks.get(i));
		}
		remote.createEmpty(folder, "mensagem", properties);
	}

	public void markRead(Message message) throws IOException, InterruptedException {
		remote.updateProperties(message.id(), Map.of("read", "1"));
	}

	/** Deletes the message for both players. */
	public void delete(Message message) throws IOException, InterruptedException {
		try {
			remote.updateProperties(message.id(), Map.of("gone", "1"));
			remote.delete(message.id());
		} catch (DriveException e) {
			// 404: already deleted. 403 is about the deletion: hidden is enough until the sender opens the mailbox.
			if (e.status() != 404 && e.status() != 403) {
				throw e;
			}
		}
	}

	private void deleteQuietly(RemoteFile file) throws InterruptedException {
		try {
			remote.delete(file.id());
		} catch (IOException e) {
			// It stays hidden, and the next time tries again.
		}
	}

	/** Two people writing the first message at once create two folders, so all of them count. */
	private static List<RemoteFile> folders(List<RemoteFile> world) {
		return world.stream().filter(f -> f.prop("shw").equals(FOLDER)).sorted(Comparator.comparing(RemoteFile::created)).toList();
	}

	private List<RemoteFile> messageFiles(List<RemoteFile> world) throws IOException, InterruptedException {
		List<RemoteFile> files = new ArrayList<>();
		for (RemoteFile folder : folders(world)) {
			remote.list(folder.id()).stream().filter(f -> f.prop("shw").equals(KIND)).forEach(files::add);
		}
		return files;
	}

	private static Message parse(RemoteFile file) {
		StringBuilder text = new StringBuilder();
		for (int i = 0; file.properties().containsKey("t%02d".formatted(i)); i++) {
			text.append(file.prop("t%02d".formatted(i)));
		}
		return new Message(file.id(), file.prop("from"), file.prop("to"), text.toString(), file.created(), !file.prop("read").isEmpty());
	}

	private static List<String> split(String text) {
		List<String> chunks = new ArrayList<>();
		StringBuilder chunk = new StringBuilder();
		int bytes = 0;
		for (int point : text.codePoints().toArray()) {
			String character = Character.toString(point);
			int size = character.getBytes(StandardCharsets.UTF_8).length;
			if (bytes + size > CHUNK_BYTES) {
				chunks.add(chunk.toString());
				chunk.setLength(0);
				bytes = 0;
			}
			chunk.append(character);
			bytes += size;
		}
		chunks.add(chunk.toString());
		return chunks;
	}
}
