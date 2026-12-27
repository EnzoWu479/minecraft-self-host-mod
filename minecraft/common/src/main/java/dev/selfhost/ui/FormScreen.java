package dev.selfhost.ui;

import dev.selfhost.mc.Canvas;
import dev.selfhost.mc.Game;
import dev.selfhost.mc.ModScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.function.Consumer;

/** Title, explanation, one or two text fields, confirm and back. */
public class FormScreen extends ModScreen {
	public record Field(String label, String initial, int maxLength) {
		public Field(String label, String initial) {
			this(label, initial, 4096);
		}
	}

	private final Screen parent;
	private final String help;
	private final List<Field> fields;
	private final String confirm;
	private final Consumer<List<String>> onConfirm;
	private final EditBox[] boxes;
	private Button confirmButton;
	private int fieldsTop;

	public FormScreen(Screen parent, String title, String help, List<Field> fields, String confirm, Consumer<List<String>> onConfirm) {
		super(Component.literal(title));
		this.parent = parent;
		this.help = help;
		this.fields = fields;
		this.confirm = confirm;
		this.onConfirm = onConfirm;
		this.boxes = new EditBox[fields.size()];
	}

	@Override
	protected void init() {
		int left = width / 2 - 150;
		MultiLineTextWidget text = addRenderableWidget(new MultiLineTextWidget(left, 36, Component.literal(help), font).setMaxWidth(300));
		fieldsTop = 36 + text.getHeight() + 10;

		for (int i = 0; i < boxes.length; i++) {
			String value = boxes[i] == null ? fields.get(i).initial() : boxes[i].getValue();
			EditBox box = new EditBox(font, left, fieldsTop + 12 + i * 38, 300, 20, Component.literal(fields.get(i).label()));
			box.setMaxLength(fields.get(i).maxLength());
			box.setValue(value);
			box.setResponder(v -> refresh());
			boxes[i] = addRenderableWidget(box);
		}
		int buttons = Math.min(height - 28, fieldsTop + boxes.length * 38 + 8);
		confirmButton = addRenderableWidget(Button.builder(Component.literal(confirm), b -> onConfirm.accept(values()))
				.bounds(left, buttons, 148, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_BACK, b -> onClose()).bounds(left + 152, buttons, 148, 20).build());
		// The first one still to fill in, such as the text of a reply.
		setInitialFocus(java.util.Arrays.stream(boxes).filter(b -> b.getValue().isEmpty()).findFirst().orElse(boxes[0]));
		refresh();
	}

	private List<String> values() {
		return java.util.Arrays.stream(boxes).map(b -> b.getValue().strip()).toList();
	}

	private void refresh() {
		if (confirmButton != null) {
			confirmButton.active = values().stream().noneMatch(String::isEmpty);
		}
	}

	@Override
	protected void draw(Canvas canvas) {
		canvas.centered(title, width / 2, 15, 0xFFFFFFFF);
		for (int i = 0; i < boxes.length; i++) {
			canvas.text(fields.get(i).label(), width / 2 - 150, fieldsTop + i * 38, 0xFFAAAAAA);
		}
	}

	@Override
	public void onClose() {
		Game.show(parent);
	}
}
