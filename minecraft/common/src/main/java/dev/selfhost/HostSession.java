package dev.selfhost;

import com.mojang.authlib.GameProfile;
import dev.selfhost.mc.Game;
import dev.selfhost.sync.LanAddresses;
import dev.selfhost.sync.Lease;
import dev.selfhost.sync.WorldArchive;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import dev.selfhost.ui.BusyScreen;
import dev.selfhost.ui.SelfHostScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.HttpUtil;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.io.IOException;
import java.net.ServerSocket;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/** The shared world this game is hosting, from the moment the lease is ours until the upload ends. */
public final class HostSession {
	private enum Phase {OPENING, ONLINE, STOPPED, SAVING}

	private static volatile HostSession current;

	private final WorldEntry entry;
	private final WorldSync sync;
	private final boolean wasDirty;
	private final String notice;
	private final ScheduledExecutorService background = Executors.newSingleThreadScheduledExecutor(
			Thread.ofPlatform().daemon().name("SelfHost heartbeat").factory());
	private volatile Lease lease;
	private volatile Phase phase = Phase.OPENING;
	private volatile MinecraftServer server;
	private boolean opened;
	private boolean warnedTakeover;

	private HostSession(WorldEntry entry, WorldSync sync, Lease lease, String notice) {
		this.entry = entry;
		this.sync = sync;
		this.lease = lease;
		this.notice = notice;
		this.wasDirty = entry.dirty;
	}

	/** Opens the already prepared local copy. Call on the client thread, holding the lease. */
	public static void open(WorldEntry entry, WorldSync sync, Lease lease, String notice) {
		HostSession session = new HostSession(entry, sync, lease, notice);
		current = session;
		long period = WorldSync.HEARTBEAT.toSeconds();
		session.background.scheduleWithFixedDelay(session::heartbeat, period, period, TimeUnit.SECONDS);

		Minecraft mc = Minecraft.getInstance();
		try {
			// If the game dies from here on, the next start knows this copy has unsent progress.
			Services.store().update(entry, () -> entry.dirty = true);
			WorldArchive.adoptPlayer(Services.store().worldDir(entry), mc.getUser().getProfileId(),
					UUIDUtil.createOfflinePlayerUUID(mc.getUser().getName()));
		} catch (IOException e) {
			session.abandon();
			BusyScreen.showError(new SelfHostScreen(new TitleScreen()), e);
		}
	}

	/** Runs from the end of the client tick: 1.21.1 crashes when a screen disappears during its own tick. */
	private void openWorld(Minecraft mc) {
		opened = true;
		new WorldOpenFlows(mc, LevelStorageSource.createDefault(Services.store().worldsDir()))
				.openWorld(entry.folderId, () -> {
					abandon();
					Game.show(new SelfHostScreen(new TitleScreen()));
				});
	}

	/** The shared session this server belongs to, or null for ordinary singleplayer worlds. */
	public static HostSession of(MinecraftServer server) {
		HostSession session = current;
		return session != null && session.server == server ? session : null;
	}

	/** Called while the server is being built, before anyone logs in. */
	public static void serverCreated(IntegratedServer server, String levelId) {
		HostSession session = current;
		if (session != null && session.phase == Phase.OPENING && session.entry.folderId.equals(levelId)) {
			session.server = server;
			// Everyone gets the UUID derived from their name, so the inventory is the same as host or as guest.
			GameProfile real = Minecraft.getInstance().getGameProfile();
			server.setSingleplayerProfile(Game.withSkin(
					UUIDUtil.createOfflinePlayerUUID(Game.name(real)), Game.name(real), real));
		}
	}

	/**
	 * Completes a guest's name-based profile with the skin of their Minecraft account, and hands over what they
	 * had in this world under that account. The UUID comes from the guest's game, so it only counts when Mojang
	 * says it belongs to that name; otherwise anyone could claim somebody else's items. Blocks on the network.
	 */
	public GameProfile completeGuest(GameProfile guest, UUID account) {
		if (account == null || account.equals(Game.id(guest))) {
			return guest; // not an original account
		}
		try {
			GameProfile real = Game.fetchProfile(server, account);
			if (real == null || !Game.name(real).equalsIgnoreCase(Game.name(guest))) {
				return guest;
			}
			WorldArchive.adoptPlayer(Services.store().worldDir(entry), account, Game.id(guest));
			return Game.withSkin(Game.id(guest), Game.name(guest), real);
		} catch (IOException | RuntimeException e) {
			Services.LOGGER.warn("Could not complete the profile of {}", Game.name(guest), e);
			return guest;
		}
	}

	static void serverStarted(MinecraftServer server) {
		if (of(server) != null) {
			server.setUsesAuthentication(false);
		}
	}

	static void serverStopped(MinecraftServer server) {
		HostSession session = of(server);
		if (session != null) {
			session.phase = Phase.STOPPED;
		}
	}

	static void tick(Minecraft mc) {
		HostSession session = current;
		if (session == null) {
			return;
		}
		if (!session.opened) {
			session.openWorld(mc);
		} else if (session.phase == Phase.OPENING) {
			IntegratedServer server = mc.getSingleplayerServer();
			if (server != null && server == session.server && mc.player != null && mc.getConnection() != null) {
				session.publish(mc, server);
			} else if (server == null && session.server == null && Game.screen() instanceof TitleScreen) {
				session.abandon(); // Minecraft refused to open the world and went back to the menu
			}
		} else if (session.phase == Phase.STOPPED && mc.getSingleplayerServer() == null && mc.level == null) {
			session.save(mc, new SelfHostScreen(new TitleScreen()));
		}
	}

	private void publish(Minecraft mc, IntegratedServer server) {
		phase = Phase.ONLINE;
		int port = isFree(25565) ? 25565 : HttpUtil.getAvailablePort();
		if (!Game.publish(server, port)) {
			say(mc, "Não consegui abrir o mundo para a rede. Saia e entre de novo.");
			return;
		}
		List<String> addresses = LanAddresses.mine();
		background.execute(() -> announce(mc, addresses, port));
		if (notice != null) {
			say(mc, notice);
		}
		say(mc, LanAddresses.hasRadmin()
				? "Mundo aberto para os amigos no Radmin VPN."
				: "Radmin VPN não encontrado: só quem está na sua rede local consegue entrar.");
	}

	private void announce(Minecraft mc, List<String> addresses, int port) {
		try {
			lease = sync.goOnline(lease, addresses, port);
		} catch (IOException e) {
			Services.LOGGER.warn("Could not announce the server, retrying", e);
			mc.execute(() -> say(mc, "Sem acesso ao Google Drive: os amigos ainda não veem o mundo aberto. Tentando de novo…"));
			background.schedule(() -> announce(mc, addresses, port), 15, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
	}

	private void heartbeat() {
		try {
			if (!sync.heartbeat(lease) && !warnedTakeover) {
				warnedTakeover = true;
				Minecraft mc = Minecraft.getInstance();
				mc.execute(() -> say(mc, "Outra pessoa abriu este mundo enquanto você estava sem conexão. "
						+ "Seu progresso será guardado numa cópia separada."));
			}
		} catch (IOException e) {
			Services.LOGGER.warn("Heartbeat failed", e);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		} catch (RuntimeException e) {
			Services.LOGGER.error("Heartbeat failed", e); // an escaped exception would cancel the schedule
		}
	}

	private void save(Minecraft mc, Screen next) {
		phase = Phase.SAVING;
		Game.show(new BusyScreen<>(next, "Salvando \"" + entry.name + "\" no Drive", progress -> {
			try {
				sync.upload(entry, lease, progress);
			} catch (WorldSync.ConflictException e) {
				sync.closeQuietly(lease);
				throw e;
			} catch (IOException e) {
				// The lease stays open on purpose: it expires and warns friends that there is unsent progress here.
				throw new IOException("O mundo NÃO foi enviado, mas está salvo neste PC. Use \"Enviar progresso\" para tentar de novo.\n\n"
						+ e.getMessage(), e);
			}
			sync.closeQuietly(lease);
			return null;
		}, done -> Game.show(next), this::end));
	}

	/** Keeps the window alive until the upload finishes when the player quits the game directly. */
	public static void finishBeforeExit(Minecraft mc, Runnable frame) {
		HostSession session = current;
		if (session == null) {
			return;
		}
		if (session.phase == Phase.STOPPED) {
			session.save(mc, new TitleScreen());
		}
		while (session.phase == Phase.SAVING && current == session) {
			frame.run();
			if (Game.screen() instanceof BusyScreen<?> busy) {
				busy.tick();
			}
		}
	}

	/** The world never opened, so there is nothing to upload. */
	private void abandon() {
		end();
		try {
			Services.store().update(entry, () -> entry.dirty = wasDirty);
		} catch (IOException e) {
			Services.LOGGER.warn("Could not update local data", e);
		}
		Lease closing = lease;
		Thread.ofPlatform().name("SelfHost release").start(() -> sync.closeQuietly(closing));
	}

	private void end() {
		background.shutdownNow();
		if (current == this) {
			current = null;
		}
	}

	private static void say(Minecraft mc, String text) {
		if (mc.player != null) {
			mc.player.sendSystemMessage(Component.literal("[Self-Host] " + text));
		}
	}

	private static boolean isFree(int port) {
		try (ServerSocket ignored = new ServerSocket(port)) {
			return true;
		} catch (IOException e) {
			return false;
		}
	}
}
