package com.sparky.lanternring.client.trees.rip;

import com.google.gson.JsonObject;
import com.sparky.lanternring.trees.rip.RipNet;
import com.sparky.lanternring.trees.rip.RipTuning;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 🌳 TREERIP (J: "every value a setting, in game too"): a slider for every tree number, two columns a page. The numbers are
 * the server's: the world's owner or an operator changes them for everyone (sent on Done); anyone else sees them.
 */
public final class RipNumbersScreen extends Screen {
	private static final int WIDE = 200, ROW = 22, PER_COLUMN = 9;
	private final Screen back;
	private int page;

	public RipNumbersScreen(Screen back) {
		super(Component.translatable("screen.lanternring.tree_numbers"));
		this.back = back;
	}

	@Override
	protected void init() {
		List<RipTuning.Num> all = RipTuning.all();
		int per = PER_COLUMN * 2, pages = (all.size() + per - 1) / per;
		page = Math.min(page, pages - 1);
		int left = width / 2 - WIDE - 6, right = width / 2 + 6, top = 40;
		for (int i = 0; i < per; i++) {
			int k = page * per + i;
			if (k >= all.size()) break;
			int col = i / PER_COLUMN, row = i % PER_COLUMN;
			Slider s = new Slider(col == 0 ? left : right, top + row * ROW, all.get(k));
			s.active = TreeRipClient.mayEdit;
			addRenderableWidget(s);
		}
		int y = Math.min(height - 26, top + PER_COLUMN * ROW + 8);
		int third = (WIDE * 2 + 12 - 12) / 3;
		addRenderableWidget(Button.builder(Component.literal("< Page " + (page + 1) + " of " + pages + " >"), b -> {
			page = (page + 1) % pages;
			rebuildWidgets();
		}).bounds(left, y, third, 20).build());
		Button reset = Button.builder(Component.literal("All back to default"), b -> {
			if (ClientPlayNetworking.canSend(RipNet.TuningEdit.TYPE)) ClientPlayNetworking.send(new RipNet.TuningEdit("{}", true));
			RipTuning.resetAll();
			rebuildWidgets();
		}).bounds(left + third + 6, y, third, 20).build();
		reset.active = TreeRipClient.mayEdit;
		addRenderableWidget(reset);
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left + 2 * (third + 6), y, third, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(font, title, width / 2, 10, 0xFF8CFFAA);
		List<RipTuning.Num> all = RipTuning.all();
		int first = page * PER_COLUMN * 2;
		String group = first < all.size() ? all.get(first).group : "";
		g.centeredText(font, (TreeRipClient.mayEdit ? "The server keeps these and sends them to everyone" : "Only the world's owner or an operator can change these")
				+ "  ·  " + group, width / 2, 24, 0xFFB9C6D8);
	}

	@Override
	public void onClose() {
		if (TreeRipClient.mayEdit && ClientPlayNetworking.canSend(RipNet.TuningEdit.TYPE)) {
			JsonObject o = new JsonObject();
			for (RipTuning.Num n : RipTuning.all()) o.addProperty(n.key, n.get());
			ClientPlayNetworking.send(new RipNet.TuningEdit(o.toString(), false));
		}
		if (back == null) super.onClose();
		else minecraft.setScreenAndShow(back);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static final class Slider extends AbstractSliderButton {
		private final RipTuning.Num n;

		Slider(int x, int y, RipTuning.Num n) {
			super(x, y, WIDE, 20, Component.empty(), (n.get() - n.min) / (n.max - n.min));
			this.n = n;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(n.label + ": " + RipTuning.format(n.get())));
		}

		@Override
		protected void applyValue() {
			double v = n.min + value * (n.max - n.min);
			n.set(Math.round(v / n.step) * n.step);
		}
	}
}
