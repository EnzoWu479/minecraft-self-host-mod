package dev.selfhost.sync;

/** A shared world this PC knows about. Mutated only through {@link LocalStore#update}. */
public final class WorldEntry {
	public String folderId;
	/** The world's hash: its folder name on Drive. Null until the first sync of a world that came by invite. */
	public String id;
	public String name;
	public String clientId;
	public String clientSecret;
	/** Drive file the local copy came from; null when nothing was synced yet. */
	public String baseFileId;
	public long baseGeneration;
	/** The local copy has progress that is not on Drive yet. */
	public boolean dirty;
}
