package dev.selfhost.ui;

import dev.selfhost.HostSession;
import dev.selfhost.Services;
import dev.selfhost.drive.DriveClient;
import dev.selfhost.sync.InviteCode;
import dev.selfhost.sync.LanAddresses;
import dev.selfhost.sync.Lease;
import dev.selfhost.sync.LocalStore;
import dev.selfhost.sync.Progress;
import dev.selfhost.sync.WorldArchive;
import dev.selfhost.sync.WorldEntry;
import dev.selfhost.sync.WorldSync;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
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
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The mod's main screen: the shared worlds and who is playing on each. */
public class SelfHostScreen extends Screen {
	private static final int REFRESH_TICKS = 200;
	private static final Map<String, Component> STATUS = new ConcurrentHashMap<>();

	private sealed interface Outcome {
	}

	private record Join(String host, String address) implements Outcome {
	}

	private record Host(WorldSync sync, Lease lease, String notice) implements Outcome {
	}

	private record Unsent(String host) implements Outcome {
	}

	private final Screen parent;
	private final LocalStore store = Services.store();
	private ChoiceList<WorldEntry> list;
	private Button play;
	private Button send;
	private Button invite;
	private Button remove;
	private int ticks;
	private volatile boolean refreshing;

	public SelfHostScreen(Screen parent) {
		super(Component.literal("Self-Host Worlds"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int left = width / 2 - 154;
		int top = height - 52;
		play = button("Jogar", left, top, 100, () -> play(list.selected(), false));
		send = button("Enviar progresso", left + 104, top, 100, () -> send(list.selected()));
		invite = button("Convidar", left + 208, top, 100, () -> invite(list.selected()));
		Button share = button("Compartilhar mundo", left, top + 24, 102, this::share);
		Button join = button("Usar convite", left + 106, top + 24, 74, this::enterCode);
		Button account = button("Conta Google", left + 184, top + 24, 72, this::account);
		remove = button("Remover", left + 260, top + 24, 48, () -> remove(list.selected()));
		send.setTooltip(Tooltip.create(Component.literal("Envia ao Drive o que ficou só neste PC, por exemplo após uma queda.")));

		list = new ChoiceList<>(minecraft, width, height - 94, 32, w -> w.name, this::describe, this::updateButtons, w -> play(w, false));
		addRenderableWidget(list);
		for (Button b : List.of(play, send, invite, share, join, account, remove)) {
			addRenderableWidget(b);
		}
		addRenderableWidget(button("<", 6, 6, 20, this::onClose));
		list.setItems(store.worlds());
		updateButtons();
		ticks = 0;
	}

	private static Button button(String text, int x, int y, int width, Runnable action) {
		return Button.builder(Component.literal(text), b -> action.run()).bounds(x, y, width, 20).build();
	}

	private void updateButtons() {
		WorldEntry selected = list == null ? null : list.selected();
		play.active = selected != null;
		send.active = selected != null && selected.dirty;
		invite.active = selected != null;
		remove.active = selected != null;
	}

	private Component describe(WorldEntry entry) {
		Component status = STATUS.getOrDefault(entry.folderId, Component.literal("Verificando…"));
		return entry.dirty ? Component.literal("Progresso não enviado · ").withStyle(ChatFormatting.GOLD).append(status) : status;
	}

	@Override
	public void tick() {
		if (ticks++ % REFRESH_TICKS == 0 && !refreshing) {
			refreshing = true;
			Thread.ofPlatform().daemon().name("SelfHost status").start(() -> {
				try {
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
		minecraft.gui.setScreen(new BusyScreen<>(this, title, work, onDone));
	}

	private void play(WorldEntry entry, boolean ignoreUnsent) {
		run("Abrindo \"" + entry.name + "\"", progress -> findOrHost(entry, ignoreUnsent, progress), outcome -> {
			switch (outcome) {
				case Join join -> ConnectScreen.startConnecting(this, minecraft, ServerAddress.parseString(join.address()),
						new ServerData(entry.name, join.address(), ServerData.Type.OTHER), false, null);
				case Host host -> HostSession.open(entry, host.sync(), host.lease(), host.notice());
				case Unsent unsent -> minecraft.gui.setScreen(new ConfirmScreen(yes -> {
					if (yes) {
						play(entry, true);
					} else {
						minecraft.gui.setScreen(this);
					}
				}, Component.literal(unsent.host() + " tem progresso não enviado"),
						Component.literal("O jogo ou a internet de " + unsent.host() + " caiu antes de enviar o mundo. O melhor é pedir para "
								+ unsent.host() + " abrir o mod e clicar em \"Enviar progresso\".\n\nSe você abrir agora, o mundo volta "
								+ "para a última versão enviada, e o progresso de " + unsent.host() + " ficará só numa cópia no PC dessa pessoa."),
						Component.literal("Abrir mesmo assim"), Component.literal("Esperar")));
			}
		});
	}

	/** The heart of the mod: join whoever is playing, wait for whoever is opening or saving, otherwise host. */
	private static Outcome findOrHost(WorldEntry entry, boolean ignoreUnsent, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		int unreachable = 0;

		while (true) {
			progress.update("Vendo se alguém está jogando…", -1);
			WorldSync.Status status = sync.inspect(entry);
			Lease lease = status.lease();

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
					Host host = host(entry, sync, progress);
					if (host != null) {
						return host;
					}
				}
				case FREE -> {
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
		}, done -> minecraft.gui.setScreen(this));
	}

	private static void uploadNow(WorldEntry entry, Progress progress) throws IOException, InterruptedException {
		WorldSync sync = Services.sync(entry);
		progress.update("Reservando o mundo…", -1);
		WorldSync.Status status = sync.inspect(entry);
		Lease lease = status.availability() == WorldSync.Availability.FREE ? sync.acquire(entry) : null;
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
			minecraft.gui.setScreen(new PickWorldScreen(this, worlds, this::share));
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
		minecraft.gui.setScreen(new FormScreen(this, "Convidar para \"" + entry.name + "\"",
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
		minecraft.gui.setScreen(new FormScreen(this, "Usar convite",
				"Cole o código que seu amigo mandou (Ctrl+V). O navegador vai abrir para você entrar com a conta Google que ele convidou.",
				List.of(new FormScreen.Field("Código de convite", "")), "Entrar", values -> {
			WorldEntry entry = InviteCode.decode(values.getFirst());
			if (entry == null) {
				BusyScreen.showError(minecraft.gui.screen(), new IOException("Esse código de convite não é válido. Copie de novo, inteiro."));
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
			}, done -> minecraft.gui.setScreen(this));
		}));
	}

	/** Signs in again, with the selected world's credential when there is one. */
	private void account() {
		WorldEntry selected = list.selected();
		if (selected != null && !selected.clientId.equals(store.ownClientId())) {
			login(selected.clientId, selected.clientSecret, () -> minecraft.gui.setScreen(this));
		} else {
			credentials(() -> minecraft.gui.setScreen(this));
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
		minecraft.gui.setScreen(new FormScreen(this, "Conta Google",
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
		}, done -> next.run());
	}

	private void remove(WorldEntry entry) {
		minecraft.gui.setScreen(new ConfirmScreen(yes -> {
			if (yes) {
				try {
					store.remove(entry);
					WorldArchive.delete(store.worldDir(entry));
				} catch (IOException e) {
					BusyScreen.showError(this, e);
					return;
				}
			}
			minecraft.gui.setScreen(this);
		}, Component.literal("Remover \"" + entry.name + "\" deste PC?"), Component.literal(entry.dirty
				? "ATENÇÃO: há progresso que ainda não foi enviado ao Drive. Ele será apagado para sempre."
				: "O mundo continua no Drive e seus amigos podem continuar jogando.")));
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics) {
		super.extractRenderState(graphics);
		graphics.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
		if (store.worlds().isEmpty()) {
			graphics.centeredText(font, "Compartilhe um mundo seu ou use o convite de um amigo.", width / 2, height / 2 - 20, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}
}
