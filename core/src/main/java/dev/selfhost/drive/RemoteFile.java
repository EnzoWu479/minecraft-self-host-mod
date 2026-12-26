package dev.selfhost.drive;

import java.time.Instant;
import java.util.Map;

public record RemoteFile(String id, String name, Instant created, Instant modified, long size, String md5,
		boolean ownedByMe, Map<String, String> properties) {
	public String prop(String key) {
		return properties.getOrDefault(key, "");
	}
}
