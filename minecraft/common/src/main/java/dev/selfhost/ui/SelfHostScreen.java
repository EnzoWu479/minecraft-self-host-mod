package dev.selfhost.ui;

import dev.selfhost.HostSession;
import dev.selfhost.Lang;
import dev.selfhost.Mail;
import dev.selfhost.Services;
import dev.selfhost.drive.DriveClient;
import dev.selfhost.drive.DriveException;
import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import dev.selfhost.sync.InviteCode;
import dev.selfhost.sync.LanAddresses;
import dev.selfhost.sync.Lease;
import dev.selfhost.sync.LocalStore;
import dev.selfhost.sync.Progress;
import dev.selfhost.sync.WorldArchive;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelStorageException;
import net.minecraft.world.level.storage.LevelSummary;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The mod's main screen: the shared worlds and who is playing on each. */
public class SelfHostScreen extends ModScreen {
	private static final int REFRESH_TICKS = 200;
	private static final int HEADER = 44;
	private static final int FOOTER = 32;
	private static final Map<String, Component> STATUS = new ConcurrentHashMap<>();
	private static final Map<String, Integer> UNREAD = new ConcurrentHashMap<>();

	private sealed interface Outcome {
	}

	private record Join(String host, String address) implements Outcome {
	}

	private record Host(WorldSync sync, Lease lease, String notice) implements Outcome {
	}

	private record Unsent(String host) implements Outcome {
	}

	private record Upgrade(String from) implements Outcome {
	}

	private record Account(Component text, int color, Component detail) {
	}

	private static final Account CHECKING = new Account(Component.translatable("selfhostworlds.account.checking"), 0xFFAAAAAA, null);
	private static final Account SIGNED_OUT = new Account(Component.translatable("selfhostworlds.account.disconnected"), 0xFFFF5555,
			Component.translatable("selfhostworlds.account.disconnected.tooltip"));
	private static volatile Account account = CHECKING;
	/** Credential whose login needs attention, or null when all is well. */
	private static volatile String brokenClient;

	private final Screen parent;
	private final LocalStore store = Services.store();
	private Button accountButton;
	private Button refresh;
	private int ticks;
	private volatile boolean refreshing;

	public SelfHostScreen(Screen parent) {
		super(Component.literal("Self-Host Worlds"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		Mail.join(null);
		addRenderableWidget(new WorldList(minecraft, width, height - HEADER - FOOTER, HEADER, store.worlds(), this::describe,
				w -> UNREAD.getOrDefault(w.folderId, 0),
				new WorldList.Actions(w -> play(w, false, false), this::send, this::invite, this::remove,
						w -> MessagesScreen.open(this, w))));
		accountButton = addRenderableWidget(button(Component.translatable("selfhostworlds.account.title"), 8, 18, 84, this::account));

		int row = Math.min(width - 16, 384);
		int share = row * 128 / 304;
		int join = row * 70 / 304;
		int update = row * 54 / 304;
		int x = (width - row) / 2;
		int y = height - 26;
		addRenderableWidget(button(Component.translatable("selfhostworlds.list.share"), x, y, share, this::share));
		addRenderableWidget(button(Component.translatable("selfhostworlds.join.title"), x += share + 4, y, join, this::enterCode));
		refresh = addRenderableWidget(button(Component.translatable("selfhostworlds.list.refresh"), x += join + 4, y, update, this::refresh));
		x += update + 4;
		addRenderableWidget(button(CommonComponents.GUI_BACK, x, y, (width + row) / 2 - x, this::onClose));
		ticks = 0;
	}

	private static Button button(Component text, int x, int y, int width, Runnable action) {
		return Button.builder(text, b -> action.run()).bounds(x, y, width, 20).build();
	}

	private Component describe(WorldEntry entry) {
		Component status = STATUS.getOrDefault(entry.folderId, Component.translatable("selfhostworlds.status.checking"));
		return entry.dirty ? Component.translatable("selfhostworlds.status.unsent").withStyle(ChatFormatting.GOLD).append(" · ").append(status) : status;
	}

	private void refresh() {
		STATUS.clear();
		account = CHECKING;
		ticks = 0;
	}

	@Override
	public void tick() {
		if (ticks++ % REFRESH_TICKS == 0 && !refreshing) {
			refreshing = true;
			Thread.ofPlatform().daemon().name("SelfHost status").start(() -> {
				try {
					checkAccount();
					for (WorldEntry entry : store.worlds()) {
						STATUS.put(entry.folderId, status(entry));
						countUnread(entry);
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					refreshing = false;
				}
			});
		}
		refresh.active = !refreshing;
		Component detail = account.detail();
		accountButton.setTooltip(detail == null ? null : Tooltip.create(detail));
	}

	/** Every credential in use, id to secret: this player's own first, then those that came with invites. */
	private Map<String, String> credentials() {
		Map<String, String> all = new LinkedHashMap<>();
		if (!store.ownClientId().isEmpty()) {
			all.put(store.ownClientId(), store.ownClientSecret());
		}
		store.worlds().forEach(w -> all.putIfAbsent(w.clientId, w.clientSecret));
		return all;
	}

	private void checkAccount() throws InterruptedException {
		Set<String> emails = new LinkedHashSet<>();
		for (Map.Entry<String, String> credential : credentials().entrySet()) {
			String id = credential.getKey();
			if (store.refreshToken(id) == null) {
				brokenClient = id;
				account = SIGNED_OUT;
				return;
			}
			try {
				emails.add(Services.drive(id, credential.getValue()).email());
			} catch (IOException | RuntimeException e) {
				Services.LOGGER.warn("Could not check the Google account", e);
				boolean expired = e instanceof DriveException drive && drive.status() == 401;
				brokenClient = expired ? id : null;
				account = expired ? new Account(Component.translatable("selfhostworlds.account.expired"), 0xFFFF5555,
						Component.translatable("selfhostworlds.account.expired.tooltip"))
						: new Account(Component.translatable("selfhostworlds.account.offline"), 0xFFFFAA00,
						Component.translatable("selfhostworlds.account.offline.tooltip"));
				return;
			}
		}
		brokenClient = null;
		account = emails.isEmpty() ? SIGNED_OUT
				: new Account(Component.translatable("selfhostworlds.account.connected"), 0xFF55FF55, Component.literal(String.join("\n", emails)));
	}

	private static Component status(WorldEntry entry) throws InterruptedException {
		try {
			WorldSync.Status status = Services.sync(entry).inspect(entry);
			String host = status.lease() == null ? "" : status.lease().host();
			return switch (status.availability()) {
				case FREE -> Component.translatable("selfhostworlds.status.free");
				case STARTING -> Component.translatable("selfhostworlds.status.starting", host).withStyle(ChatFormatting.YELLOW);
				case ONLINE -> Component.translatable("selfhostworlds.status.online", host).withStyle(ChatFormatting.GREEN);
				case SAVING -> Component.translatable("selfhostworlds.status.saving", host).withStyle(ChatFormatting.YELLOW);
				case STALE -> Component.translatable("selfhostworlds.status.stale", host).withStyle(ChatFormatting.GOLD);
			};
		} catch (IOException | RuntimeException e) {
			Services.LOGGER.warn("Could not read the status of {}", entry.name, e);
			String text = e.getMessage();
			return (text != null && text.contains(" ") ? Component.literal(text)
					: Component.translatable("selfhostworlds.status.no_connection")).withStyle(ChatFormatting.RED);
		}
	}

	private static void countUnread(WorldEntry entry) throws InterruptedException {
		try {
			UNREAD.put(entry.folderId, Services.mailbox(entry).unread(entry).size());
		} catch (IOException | RuntimeException e) {
			Services.LOGGER.warn("Could not check the messages of {}", entry.name, e); // the status already shows the problem
		}
	}

	private <T> void run(String title, BusyScreen.Work<T> work, java.util.function.Consumer<T> onDone) {
		Game.show(new BusyScreen<>(this, title, work, onDone));
	}

	private void play(WorldEntry entry, boolean ignoreUnsent, boolean allowUpgrade) {
		run(Lang.get("selfhostworlds.play.title", entry.name), progress -> findOrHost(entry, ignoreUnsent, allowUpgrade, progress), outcome -> {
			switch (outcome) {
				case Join join -> {
					Mail.join(entry);
					ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(join.address()),
							new ServerData(entry.name, join.address(), ServerData.Type.OTHER), false, null);
				}
				case Host host -> HostSession.open(entry, host.sync(), host.lease(), host.notice());
				case Unsent unsent -> Game.show(new ConfirmScreen(yes -> {
					if (yes) {
						play(entry, true, allowUpgrade);
					} else {
						Game.show(this);
					}
				}, Component.translatable("selfhostworlds.unsent.title", unsent.host()),
						Component.translatable("selfhostworlds.unsent.text", unsent.host()),
						Component.translatable("selfhostworlds.unsent.open"), Component.translatable("selfhostworlds.unsent.wait")));
				case Upgrade upgrade -> Game.show(new ConfirmScreen(yes -> {
					if (yes) {
						play(entry, ignoreUnsent, true);
					} else {
						Game.show(this);
					}
				}, Component.translatable("selfhostworlds.upgrade.title", Game.version()),
						Component.translatable("selfhostworlds.upgrade.text", upgrade.from(), Game.version()),
						Component.translatable("selfhostworlds.upgrade.open"), CommonComponents.GUI_BACK));
			}
		});
	}

	/** The heart of the mod: join whoever is playing, wait for whoever is opening or saving, otherwise host. */
	private static Outcome findOrHost(WorldEntry entry, boolean ignoreUnsent, boolean allowUpgrade, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		int unreachable = 0;

		while (true) {
			progress.update(Lang.get("selfhostworlds.play.looking"), -1);
			WorldSync.Status status = sync.inspect(entry);
			Lease lease = status.lease();
			String older = allowUpgrade ? null : sync.olderVersion(status);

			switch (status.availability()) {
				case ONLINE -> {
					progress.update(Lang.get("selfhostworlds.play.connecting", lease.host()), -1);
					String address = LanAddresses.firstReachable(lease.addresses(), lease.port());
					if (address != null) {
						return new Join(lease.host(), address + ":" + lease.port());
					}
					if (++unreachable >= 3) {
						throw new IOException(Lang.get(LanAddresses.hasRadmin() ? "selfhostworlds.play.unreachable.network"
								: "selfhostworlds.play.unreachable.radmin", lease.host()));
					}
				}
				case STARTING -> progress.update(Lang.get("selfhostworlds.play.wait_starting", lease.host()), -1);
				case SAVING -> progress.update(Lang.get("selfhostworlds.play.wait_saving", lease.host()), -1);
				case STALE -> {
					if (!ignoreUnsent) {
						return new Unsent(lease.host());
					}
					if (older != null) {
						return new Upgrade(older);
					}
					Host host = host(entry, sync, progress);
					if (host != null) {
						return host;
					}
				}
				case FREE -> {
					if (older != null) {
						return new Upgrade(older);
					}
					Host host = host(entry, sync, progress);
					if (host != null) {
						return host;
					}
				}
			}
			Thread.sleep(3000);
		}
	}

	private static Host host(WorldEntry entry, WorldSync sync, Progress progress) throws IOException, InterruptedException {
		progress.update(Lang.get("selfhostworlds.play.reserving"), -1);
		Lease lease = sync.acquire(entry);
		if (lease == null) {
			return null;
		}
		// A big download can outlast the lease, so keep it alive meanwhile.
		Thread keeper = keepAlive(sync, lease);
		try {
			String notice = sync.prepare(entry, progress);
			if (Thread.interrupted()) {
				throw new InterruptedException();
			}
			return new Host(sync, lease, notice);
		} catch (IOException | InterruptedException | RuntimeException e) {
			sync.closeQuietly(lease);
			throw e;
		} finally {
			keeper.interrupt();
		}
	}

	private static Thread keepAlive(WorldSync sync, Lease lease) {
		return Thread.ofPlatform().daemon().name("SelfHost keep-alive").start(() -> {
			try {
				while (true) {
					Thread.sleep(WorldSync.HEARTBEAT);
					try {
						sync.heartbeat(lease);
					} catch (IOException e) {
						Services.LOGGER.warn("Heartbeat failed", e);
					}
				}
			} catch (InterruptedException e) {
				// Done.
			}
		});
	}

	private void send(WorldEntry entry) {
		run(Lang.get("selfhostworlds.send.title", entry.name), progress -> {
			uploadNow(entry, progress);
			return null;
		}, done -> Game.show(this));
	}

	private static void uploadNow(WorldEntry entry, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		progress.update(Lang.get("selfhostworlds.send.reserving"), -1);
		Lease lease = sync.withRetries(progress, () ->
				sync.inspect(entry).availability() == WorldSync.Availability.FREE ? sync.acquire(entry) : null);
		if (lease == null) {
			throw new IOException(Lang.get("selfhostworlds.send.busy"));
		}
		Thread keeper = keepAlive(sync, lease);
		try {
			sync.upload(entry, lease, progress);
		} finally {
			keeper.interrupt();
			sync.closeQuietly(lease);
		}
	}

	private void share() {
		withOwnAccount(() -> {
			List<LevelSummary> worlds;
			try {
				worlds = minecraft.getLevelSource().loadLevelSummaries(minecraft.getLevelSource().findLevelCandidates()).join()
						.stream().filter(w -> !w.isDisabled()).sorted().toList();
			} catch (LevelStorageException e) {
				BusyScreen.showError(this, e);
				return;
			}
			Game.show(new PickWorldScreen(this, worlds, this::share));
		});
	}

	private void share(LevelSummary world) {
		Path source = minecraft.getLevelSource().getLevelPath(world.getLevelId());
		UUID account = minecraft.getUser().getProfileId();
		UUID shared = UUIDUtil.createOfflinePlayerUUID(minecraft.getUser().getName());

		run(Lang.get("selfhostworlds.share.title", world.getLevelName()), progress -> {
			WorldEntry entry = new WorldEntry();
			entry.name = world.getLevelName();
			entry.clientId = store.ownClientId();
			entry.clientSecret = store.ownClientSecret();
			progress.update(Lang.get("selfhostworlds.share.folder"), -1);
			entry.id = WorldSync.newId();
			DriveClient drive = Services.drive(entry.clientId, entry.clientSecret);
			entry.folderId = drive.createFolder(drive.mainFolder(), entry.id, Map.of("shw", "folder"));

			progress.update(Lang.get("selfhostworlds.share.copying"), -1);
			Path copy = store.worldDir(entry);
			try {
				WorldArchive.copy(source, copy);
				WorldArchive.adoptPlayer(copy, account, shared);
			} catch (IOException e) {
				WorldArchive.delete(copy);
				throw e;
			}
			entry.dirty = true;
			store.add(entry); // from here on a failed upload can be retried with "Send progress"
			uploadNow(entry, progress);
			return entry;
		}, this::invite);
	}

	private void invite(WorldEntry entry) {
		minecraft.keyboardHandler.setClipboard(InviteCode.encode(entry));
		Game.show(new FormScreen(this, Lang.get("selfhostworlds.invite.title", entry.name),
				Lang.get("selfhostworlds.invite.help"),
				List.of(new FormScreen.Field(Lang.get("selfhostworlds.invite.email"), "")), Lang.get("selfhostworlds.invite.confirm"), values ->
				run(Lang.get("selfhostworlds.invite.working"), progress -> {
					DriveClient drive = Services.drive(entry.clientId, entry.clientSecret);
					drive.share(entry.folderId, values.getFirst());
					return null;
				}, done -> invite(entry))));
	}

	private void enterCode() {
		Game.show(new FormScreen(this, Lang.get("selfhostworlds.join.title"),
				Lang.get("selfhostworlds.join.help"),
				List.of(new FormScreen.Field(Lang.get("selfhostworlds.join.code"), "")), Lang.get("selfhostworlds.join.confirm"), values -> {
			WorldEntry entry = InviteCode.decode(values.getFirst());
			if (entry == null) {
				BusyScreen.showError(Game.screen(), new IOException(Lang.get("selfhostworlds.join.invalid")));
				return;
			}
			run(Lang.get("selfhostworlds.join.working", entry.name), progress -> {
				if (store.refreshToken(entry.clientId) == null) {
					progress.update(Lang.get("selfhostworlds.account.browser"), -1);
					Services.login(entry.clientId, entry.clientSecret);
				}
				progress.update(Lang.get("selfhostworlds.join.checking"), -1);
				if (Services.sync(entry).inspect(entry).latest() == null) {
					// Drive answers an empty list, not an error, for folders this account cannot see.
					throw new IOException(Lang.get("selfhostworlds.join.no_access"));
				}
				if (store.worlds().stream().noneMatch(w -> w.folderId.equals(entry.folderId))) {
					store.add(entry);
				}
				return null;
			}, done -> Game.show(this));
		}));
	}

	/** Signs in again: with the credential that has a problem, else with this player's own, else with a friend's. */
	private void account() {
		Map<String, String> credentials = credentials();
		String id = brokenClient != null && credentials.containsKey(brokenClient) ? brokenClient
				: credentials.keySet().stream().findFirst().orElse("");
		if (id.equals(store.ownClientId())) {
			credentials(() -> Game.show(this));
		} else {
			login(id, credentials.get(id), () -> Game.show(this));
		}
	}

	private void withOwnAccount(Runnable next) {
		if (store.refreshToken(store.ownClientId()) != null) {
			next.run();
		} else {
			credentials(next);
		}
	}

	private void credentials(Runnable next) {
		Game.show(new FormScreen(this, Lang.get("selfhostworlds.account.title"),
				Lang.get("selfhostworlds.account.help"),
				List.of(new FormScreen.Field(Lang.get("selfhostworlds.account.client_id"), store.ownClientId()),
						new FormScreen.Field(Lang.get("selfhostworlds.account.client_secret"), store.ownClientSecret())),
				Lang.get("selfhostworlds.account.sign_in"), values -> {
			try {
				store.setOwnClient(values.get(0), values.get(1));
			} catch (IOException e) {
				BusyScreen.showError(this, e);
				return;
			}
			login(values.get(0), values.get(1), next);
		}));
	}

	private void login(String clientId, String clientSecret, Runnable next) {
		run(Lang.get("selfhostworlds.account.title"), progress -> {
			progress.update(Lang.get("selfhostworlds.account.browser"), -1);
			Services.login(clientId, clientSecret);
			return null;
		}, done -> {
			refresh();
			next.run();
		});
	}

	private void remove(WorldEntry entry) {
		Game.show(new ConfirmScreen(yes -> {
			if (yes) {
				try {
					store.remove(entry);
					WorldArchive.delete(store.worldDir(entry));
				} catch (IOException e) {
					BusyScreen.showError(this, e);
					return;
				}
			}
			Game.show(this);
		}, Component.translatable("selfhostworlds.remove.title", entry.name), Component.translatable(entry.dirty
				? "selfhostworlds.remove.unsent"
				: "selfhostworlds.remove.text")));
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 24, 0xFFFFFFFF);
		canvas.text(account.text(), 8, 6, account.color());
		if (store.worlds().isEmpty()) {
			canvas.centered(Component.translatable("selfhostworlds.list.empty"), width / 2, height / 2 - 20, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
