package com.sparky.lanternring.client;

import com.sparky.lanternring.speed.SpeedNumbers;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * ⚡ SUPERSPEED's page: every number as a slider (J: "i want sliders please"). The feel buttons on top pick which feel's
 * numbers the left column shows (and switch the feel you run with, live); the right column is shared by all three.
 * Changes apply at once and are saved to config/lanternring-superspeed.json. Opened from the Ring Lab (Updates tab,
 * "Super speed") or with /lanternring speed.
 */
public class SuperSpeedScreen extends Screen {
	private static final int ROW = 22, TOP = 56, COL_W = 200, GAP = 12;

	private final Screen parent;
	private int scroll, maxScroll, shown;

	public SuperSpeedScreen(Screen parent) {
		super(Component.translatable("speed.lanternring.title"));
		this.parent = parent;
	}

	private final class Slider extends AbstractSliderButton {
		private final SpeedNumbers.Num num;
		private final SpeedNumbers.Feel feel;

		Slider(int x, int y, int w, SpeedNumbers.Num num, SpeedNumbers.Feel feel) {
			super(x, y, w, 20, Component.empty(), (SuperSpeedClient.numbers().get(feel, num.key()) - num.min()) / (num.max() - num.min()));
			this.num = num;
			this.feel = feel;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			double v = SuperSpeedClient.numbers().get(feel, num.key());
			Component name = Component.translatable("speed.lanternring.num." + num.key());
			boolean changed = !SuperSpeedClient.numbers().isDefault(feel, num.key());
			setMessage(Component.empty().append(name).append(": ").append(Component.literal(num.show(v)).withStyle(changed ? ChatFormatting.GREEN : ChatFormatting.WHITE)));
			setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("speed.lanternring.tip." + num.key())));
		}

		@Override
		protected void applyValue() {
			SuperSpeedClient.numbers().set(feel, num.key(), num.min() + value * (num.max() - num.min()));
			updateMessage();
		}

		@Override
		public void onRelease(net.minecraft.client.input.MouseButtonEvent event) {
			super.onRelease(event);
			SuperSpeedClient.save();
		}
	}

	@Override
	protected void init() {
		SpeedNumbers.Feel feel = SuperSpeedClient.feel();
		// The three feels: pick one to see (and run with) its numbers.
		int bw = 96, bx = width / 2 - (bw * 3 + 8) / 2;
		for (SpeedNumbers.Feel f : SpeedNumbers.Feel.values()) {
			Component name = Component.translatable("lab.lanternring.speed_feel." + f.id());
			Button b = addRenderableWidget(Button.builder(f == feel ? name.copy().withStyle(ChatFormatting.GREEN, ChatFormatting.UNDERLINE) : name, x -> {
				SuperSpeedClient.setFeel(f);
				rebuildWidgets();
			}).bounds(bx + f.ordinal() * (bw + 4), 22, bw, 18).build());
			b.active = f != feel;
		}
		List<SpeedNumbers.Num> left = SpeedNumbers.perFeel(), right = SpeedNumbers.shared();
		int rows = Math.max(left.size(), right.size());
		shown = Math.max(1, Math.min(rows, (height - TOP - 34) / ROW));
		maxScroll = rows - shown;
		scroll = Math.clamp(scroll, 0, Math.max(0, maxScroll));
		int colW = Math.min(COL_W, (width - 24 - GAP) / 2);
		int x0 = width / 2 - colW - GAP / 2, x1 = width / 2 + GAP / 2;
		addColumn(left, x0, colW, feel);
		addColumn(right, x1, colW, SpeedNumbers.Feel.SMOOTH);
		int y = height - 26;
		addRenderableWidget(Button.builder(Component.translatable("speed.lanternring.reset_feel"), b -> {
			for (SpeedNumbers.Num n : SpeedNumbers.perFeel()) SuperSpeedClient.numbers().reset(feel, n.key());
			SuperSpeedClient.save();
			rebuildWidgets();
		}).bounds(width / 2 - 154, y, 100, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("speed.lanternring.reset_shared"), b -> {
			for (SpeedNumbers.Num n : SpeedNumbers.shared()) SuperSpeedClient.numbers().reset(SpeedNumbers.Feel.SMOOTH, n.key());
			SuperSpeedClient.save();
			rebuildWidgets();
		}).bounds(width / 2 - 50, y, 100, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(width / 2 + 54, y, 100, 20).build());
	}

	private void addColumn(List<SpeedNumbers.Num> nums, int x, int w, SpeedNumbers.Feel feel) {
		for (int i = 0; i < nums.size(); i++) {
			int row = i - scroll;
			if (row < 0 || row >= shown) continue;
			addRenderableWidget(new Slider(x, TOP + row * ROW, w, nums.get(i), feel));
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		int next = Math.clamp(scroll - 2L * (long) Math.signum(scrollY), 0, Math.max(0, maxScroll));
		if (next == scroll) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
		scroll = next;
		rebuildWidgets();
		return true;
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
		super.extractRenderState(graphics, mouseX, mouseY, partialTick);
		graphics.centeredText(font, title.getString(), width / 2, 8, 0xFF55FF77);
		int colW = Math.min(COL_W, (width - 24 - GAP) / 2);
		int x0 = width / 2 - colW - GAP / 2, x1 = width / 2 + GAP / 2;
		String feelName = Component.translatable("lab.lanternring.speed_feel." + SuperSpeedClient.feel().id()).getString();
		graphics.centeredText(font, Component.translatable("speed.lanternring.feel_numbers", feelName).getString(), x0 + colW / 2, TOP - 12, 0xFFAAAAAA);
		graphics.centeredText(font, Component.translatable("speed.lanternring.shared_numbers").getString(), x1 + colW / 2, TOP - 12, 0xFFAAAAAA);
		if (scroll > 0) graphics.text(font, "▲", x0 - 10, TOP + 6, 0xFFAAAAAA);
		if (scroll < maxScroll) graphics.text(font, "▼", x0 - 10, TOP + (shown - 1) * ROW + 6, 0xFFAAAAAA);
	}

	@Override
	public void onClose() {
		SuperSpeedClient.save();
		minecraft.setScreenAndShow(parent);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	/** Every slider's key (tests). */
	public static List<String> keys() {
		List<String> out = new ArrayList<>();
		for (SpeedNumbers.Num n : SpeedNumbers.ALL) out.add(n.key());
		return out;
	}
}
