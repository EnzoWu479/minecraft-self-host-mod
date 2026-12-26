package dev.selfhost.ui;

import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelSummary;

import java.util.List;
import java.util.function.Consumer;

/** Chooses which singleplayer world to share. */
class PickWorldScreen extends ModScreen {
	private final Screen parent;
	private final List<LevelSummary> worlds;
	private final Consumer<LevelSummary> onPick;
	private ChoiceList<LevelSummary> list;
	private Button pick;

	PickWorldScreen(Screen parent, List<LevelSummary> worlds, Consumer<LevelSummary> onPick) {
		super(Component.literal("Escolha o mundo para compartilhar"));
		this.parent = parent;
		this.worlds = worlds;
		this.onPick = onPick;
	}

	@Override
	protected void init() {
		pick = Button.builder(Component.literal("Compartilhar"), b -> onPick.accept(list.selected()))
				.bounds(width / 2 - 152, height - 28, 150, 20).build();
		list = addRenderableWidget(new ChoiceList<>(minecraft, width, height - 72, 36, LevelSummary::getLevelName,
				w -> Component.literal(w.getLevelId()), () -> pick.active = list != null && list.selected() != null, onPick));
		addRenderableWidget(pick);
		addRenderableWidget(Button.builder(Component.literal("Voltar"), b -> onClose()).bounds(width / 2 + 2, height - 28, 150, 20).build());
		list.setItems(worlds);
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 14, 0xFFFFFFFF);
		if (worlds.isEmpty()) {
			canvas.centered("Crie um mundo no Um jogador primeiro.", width / 2, height / 2 - 4, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
