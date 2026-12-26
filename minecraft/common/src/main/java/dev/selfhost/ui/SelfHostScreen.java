package dev.selfhost.ui;

import dev.selfhost.HostSession;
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

	private record Account(String text, int color, String detail) {
	}

	private static final Account CHECKING = new Account("Google: verificando…", 0xFFAAAAAA, null);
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
		addRenderableWidget(new WorldList(minecraft, width, height - HEADER - FOOTER, HEADER, store.worlds(), this::describe,
				new WorldList.Actions(w -> play(w, false, false), this::send, this::invite, this::remove)));
		accountButton = addRenderableWidget(button("Conta Google", 8, 18, 84, this::account));

		// "Voltar" sits exactly in the center, with the same width on both sides.
		int side = Math.clamp((width - 90) / 2, 130, 152);
		int back = Math.min(72, width - 16 - 2 * side);
		int left = width / 2 - back / 2 - 4 - side;
		int right = width / 2 - back / 2 + back + 4;
		int join = (side - 4) * 70 / 126;
		int y = height - 26;
		addRenderableWidget(button("Compartilhar mundo", left, y, side, this::share));
		addRenderableWidget(button("Voltar", left + side + 4, y, back, this::onClose));
		addRenderableWidget(button("Usar convite", right, y, join, this::enterCode));
		refresh = addRenderableWidget(button("Atualizar", right + join + 4, y, side - 4 - join, this::refresh));
		ticks = 0;
	}

	private static Button button(String text, int x, int y, int width, Runnable action) {
		return Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, width, 20).build();
	}

	private Component describe(WorldEntry entry) {
		Component status = STATUS.getOrDefault(entry.folderId, Component.literal("Verificando…"));
		return entry.dirty ? Component.literal("Progresso não enviado · ").withStyle(ChatFormatting.GOLD).append(status) : status;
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
					}
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				} finally {
					refreshing = false;
				}
			});
		}
		refresh.active = !refreshing;
		String detail = account.detail();
		accountButton.setTooltip(detail == null ? null : Tooltip.create(Component.literal(detail)));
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
				account = new Account("Google: desconectado", 0xFFFF5555, "Clique para entrar com sua conta Google.");
				return;
			}
			try {
				emails.add(Services.drive(id, credential.getValue()).email());
			} catch (IOException | RuntimeException e) {
				Services.LOGGER.warn("Could not check the Google account", e);
				boolean expired = e instanceof DriveException drive && drive.status() == 401;
				brokenClient = expired ? id : null;
				account = expired ? new Account("Google: login expirado", 0xFFFF5555, "Clique para entrar de novo.")
						: new Account("Google: sem conexão", 0xFFFFAA00, "Não consegui falar com o Google agora.");
				return;
			}
		}
		brokenClient = null;
		account = emails.isEmpty() ? new Account("Google: desconectado", 0xFFFF5555, "Clique para entrar com sua conta Google.")
				: new Account("Google: conectado", 0xFF55FF55, String.join("\n", emails));
	}

	private static Component status(WorldEntry entry) throws InterruptedException {
		try {
			WorldSync.Status status = Services.sync(entry).inspect(entry);
			String host = status.lease() == null ? "" : status.lease().host();
			return switch (status.availability()) {
				case FREE -> Component.literal("Ninguém jogando");
				case STARTING -> Component.literal(host + " está abrindo o mundo…").withStyle(ChatFormatting.YELLOW);
				case ONLINE -> Component.literal(host + " está jogando").withStyle(ChatFormatting.GREEN);
				case SAVING -> Component.literal(host + " está salvando o mundo…").withStyle(ChatFormatting.YELLOW);
				case STALE -> Component.literal(host + " caiu sem enviar o progresso").withStyle(ChatFormatting.GOLD);
			};
		} catch (IOException | RuntimeException e) {
			Services.LOGGER.warn("Could not read the status of {}", entry.name, e);
			String text = e.getMessage();
			return Component.literal(text != null && text.contains(" ") ? text : "Sem conexão com o Google Drive").withStyle(ChatFormatting.RED);
		}
	}

	private <T> void run(String title, BusyScreen.Work<T> work, java.util.function.Consumer<T> onDone) {
		Game.show(new BusyScreen<>(this, title, work, onDone));
	}

	private void play(WorldEntry entry, boolean ignoreUnsent, boolean allowUpgrade) {
		run("Abrindo \"" + entry.name + "\"", progress -> findOrHost(entry, ignoreUnsent, allowUpgrade, progress), outcome -> {
			switch (outcome) {
				case Join join -> ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(join.address()),
						new ServerData(entry.name, join.address(), ServerData.Type.OTHER), false, null);
				case Host host -> HostSession.open(entry, host.sync(), host.lease(), host.notice());
				case Unsent unsent -> Game.show(new ConfirmScreen(yes -> {
					if (yes) {
						play(entry, true, allowUpgrade);
					} else {
						Game.show(this);
					}
				}, Component.literal(unsent.host() + " tem progresso não enviado"),
						Component.literal("O jogo ou a internet de " + unsent.host() + " caiu antes de enviar o mundo. O melhor é pedir para "
								+ unsent.host() + " abrir o mod e clicar em \"Enviar progresso\".\n\nSe você abrir agora, o mundo volta "
								+ "para a última versão enviada, e o progresso de " + unsent.host() + " ficará só numa cópia no PC dessa pessoa."),
						Component.literal("Abrir mesmo assim"), Component.literal("Esperar")));
				case Upgrade upgrade -> Game.show(new ConfirmScreen(yes -> {
					if (yes) {
						play(entry, ignoreUnsent, true);
					} else {
						Game.show(this);
					}
				}, Component.literal("Converter o mundo para o Minecraft " + Game.version() + "?"),
						Component.literal("Este mundo é do Minecraft " + upgrade.from() + ". Se você abrir agora, ele será convertido para o "
								+ Game.version() + ", e quem joga na versão antiga não conseguirá mais entrar.\n\nSe o grupo ainda usa o "
								+ upgrade.from() + ", volte e abra o jogo nessa versão."),
						Component.literal("Converter e abrir"), Component.literal("Voltar")));
			}
		});
	}

	/** The heart of the mod: join whoever is playing, wait for whoever is opening or saving, otherwise host. */
	private static Outcome findOrHost(WorldEntry entry, boolean ignoreUnsent, boolean allowUpgrade, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		int unreachable = 0;

		while (true) {
			progress.update("Vendo se alguém está jogando…", -1);
			WorldSync.Status status = sync.inspect(entry);
			Lease lease = status.lease();
			String older = allowUpgrade ? null : sync.olderVersion(status);

			switch (status.availability()) {
				case ONLINE -> {
					progress.update("Conectando a " + lease.host() + "…", -1);
					String address = LanAddresses.firstReachable(lease.addresses(), lease.port());
					if (address != null) {
						return new Join(lease.host(), address + ":" + lease.port());
					}
					if (++unreachable >= 3) {
						throw new IOException(lease.host() + " está jogando, mas seu PC não consegue se conectar.\n\n"
								+ (LanAddresses.hasRadmin() ? "Confira se vocês estão na mesma rede do Radmin VPN e se o Firewall do Windows de "
								+ lease.host() + " permite o Java." : "O Radmin VPN não está ligado neste PC. Ligue e tente de novo."));
					}
				}
				case STARTING -> progress.update(lease.host() + " está abrindo o mundo. Você entra assim que estiver pronto…", -1);
				case SAVING -> progress.update(lease.host() + " está salvando o mundo. Aguarde…", -1);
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
		progress.update("Ninguém jogando. Reservando o mundo para você…", -1);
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
		run("Enviando \"" + entry.name + "\"", progress -> {
			uploadNow(entry, progress);
			return null;
		}, done -> Game.show(this));
	}

	private static void uploadNow(WorldEntry entry, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		progress.update("Reservando o mundo…", -1);
		Lease lease = sync.withRetries(progress, () ->
				sync.inspect(entry).availability() == WorldSync.Availability.FREE ? sync.acquire(entry) : null);
		if (lease == null) {
			throw new IOException("Outra pessoa está com o mundo aberto ou tem progresso não enviado. Tente de novo depois.");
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

		run("Compartilhando \"" + world.getLevelName() + "\"", progress -> {
			WorldEntry entry = new WorldEntry();
			entry.name = world.getLevelName();
			entry.clientId = store.ownClientId();
			entry.clientSecret = store.ownClientSecret();
			progress.update("Criando a pasta no Drive…", -1);
			entry.id = WorldSync.newId();
			DriveClient drive = Services.drive(entry.clientId, entry.clientSecret);
			entry.folderId = drive.createFolder(drive.mainFolder(), entry.id, Map.of("shw", "folder"));

			progress.update("Copiando o mundo…", -1);
			Path copy = store.worldDir(entry);
			try {
				WorldArchive.copy(source, copy);
				WorldArchive.adoptPlayer(copy, account, shared);
			} catch (IOException e) {
				WorldArchive.delete(copy);
				throw e;
			}
			entry.dirty = true;
			store.add(entry); // from here on a failed upload can be retried with "Enviar progresso"
			uploadNow(entry, progress);
			return entry;
		}, this::invite);
	}

	private void invite(WorldEntry entry) {
		minecraft.keyboardHandler.setClipboard(InviteCode.encode(entry));
		Game.show(new FormScreen(this, "Convidar para \"" + entry.name + "\"",
				"O código de convite já foi copiado: mande para o seu amigo.\n\nDigite também o e-mail da conta Google dele, "
						+ "para liberar o acesso ao mundo no Drive.",
				List.of(new FormScreen.Field("E-mail Google do amigo", "")), "Liberar acesso", values ->
				run("Convidando", progress -> {
					DriveClient drive = Services.drive(entry.clientId, entry.clientSecret);
					drive.share(entry.folderId, values.getFirst());
					return null;
				}, done -> invite(entry))));
	}

	private void enterCode() {
		Game.show(new FormScreen(this, "Usar convite",
				"Cole o código que seu amigo mandou (Ctrl+V). O navegador vai abrir para você entrar com a conta Google que ele convidou.",
				List.of(new FormScreen.Field("Código de convite", "")), "Entrar", values -> {
			WorldEntry entry = InviteCode.decode(values.getFirst());
			if (entry == null) {
				BusyScreen.showError(Game.screen(), new IOException("Esse código de convite não é válido. Copie de novo, inteiro."));
				return;
			}
			run("Entrando em \"" + entry.name + "\"", progress -> {
				if (store.refreshToken(entry.clientId) == null) {
					progress.update("Entre com sua conta Google no navegador…", -1);
					Services.login(entry.clientId, entry.clientSecret);
				}
				progress.update("Conferindo o acesso…", -1);
				if (Services.sync(entry).inspect(entry).latest() == null) {
					// Drive answers an empty list, not an error, for folders this account cannot see.
					throw new IOException("Sua conta Google não vê este mundo. Peça ao dono para liberar o seu e-mail em \"Convidar\". "
							+ "Se você entrou com a conta errada, troque em \"Conta Google\".");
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
		Game.show(new FormScreen(this, "Conta Google",
				"Só quem compartilha um mundo precisa preencher isto, uma única vez. O passo a passo para criar a credencial grátis "
						+ "no Google Cloud está no README do mod.\n\nQuem recebeu um convite deve usar \"Usar convite\".",
				List.of(new FormScreen.Field("ID do cliente", store.ownClientId()),
						new FormScreen.Field("Chave secreta do cliente", store.ownClientSecret())), "Entrar com Google", values -> {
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
		run("Conta Google", progress -> {
			progress.update("Entre com sua conta Google no navegador…", -1);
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
		}, Component.literal("Remover \"" + entry.name + "\" deste PC?"), Component.literal(entry.dirty
				? "ATENÇÃO: há progresso que ainda não foi enviado ao Drive. Ele será apagado para sempre."
				: "O mundo continua no Drive e seus amigos podem continuar jogando.")));
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 24, 0xFFFFFFFF);
		canvas.text(account.text(), 8, 6, account.color());
		if (store.worlds().isEmpty()) {
			canvas.centered("Compartilhe um mundo seu ou use o convite de um amigo.", width / 2, height / 2 - 20, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
