package dev.selfhost.sync;

import dev.selfhost.drive.RemoteFile;

import java.util.List;

/** A small file in the world folder that says who has the world open. */
public record Lease(RemoteFile file) {
	static final String KIND = "lease";
	static final String STARTING = "starting";
	static final String ONLINE = "online";
	static final String SAVING = "saving";
	static final String CLOSED = "closed";

	public String id() {
		return file.id();
	}

	public String host() {
		return file.prop("host");
	}

	public String device() {
		return file.prop("device");
	}

	public String state() {
		return file.prop("state");
	}

	public String version() {
		return file.prop("mc");
	}

	public List<String> addresses() {
		return file.prop("ips").isEmpty() ? List.of() : List.of(file.prop("ips").split(","));
	}

	public int port() {
		try {
			return Integer.parseInt(file.prop("port"));
		} catch (NumberFormatException e) {
			return 0;
		}
	}
}
