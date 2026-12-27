package dev.selfhost.ui;

import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

/** One whole message. */
class MessageScreen extends ModScreen {
	private final Screen parent;
	private final String text;
	private final Runnable reply;
	private final Runnable delete;

	/** @param reply null when there is nobody to reply to */
	MessageScreen(Screen parent, String title, String text, Runnable reply, Runnable delete) {
		super(Component.literal(title));
		this.parent = parent;
		this.text = text;
		this.reply = reply;
		this.delete = delete;
	}

	@Override
	protected void init() {
		int left = width / 2 - 152;
		int y = height - 28;
		addRenderableWidget(new MultiLineTextWidget(left, 40, Component.literal(text), font).setMaxWidth(304));
		Button answer = addRenderableWidget(Button.builder(Component.translatable("selfhostworlds.messages.reply"), b -> reply.run())
				.bounds(left, y, 98, 20).build());
		answer.active = reply != null;
		addRenderableWidget(Button.builder(Component.translatable("selfhostworlds.messages.delete"), b -> delete.run())
				.bounds(left + 102, y, 100, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose()).bounds(left + 206, y, 98, 20).build());
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 15, 0xFFFFFFFF);
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
