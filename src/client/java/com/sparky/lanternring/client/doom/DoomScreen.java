package com.sparky.lanternring.client.doom;

import com.google.gson.JsonObject;
import com.sparky.lanternring.doom.DoomNet;
import com.sparky.lanternring.doom.DoomTuning;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 🎭 DOOMGAME (J: "every value a setting, in game too"): the Doom page, a slider for every Doom number, two columns a
 * page. The numbers are the server's: the world's owner or an operator changes them for everyone (sent on Done);
 * anyone else sees them and gets them put back.
 */
public final class DoomScreen extends Screen {
	private static final int WIDE = 190, ROW = 22, PER_COLUMN = 10;
	private int page;

	public DoomScreen() {
		super(Component.translatable("doom.lanternring.settings"));
	}

	@Override
	protected void init() {
		List<DoomTuning.Num> all = DoomTuning.all();
		int per = PER_COLUMN * 2, pages = (all.size() + per - 1) / per;
		page = Math.min(page, pages - 1);
		int left = width / 2 - WIDE - 6, right = width / 2 + 6, top = 36;
		for (int i = 0; i < per; i++) {
			int k = page * per + i;
			if (k >= all.size()) break;
			int col = i / PER_COLUMN, row = i % PER_COLUMN;
			Slider s = new Slider(col == 0 ? left : right, top + row * ROW, all.get(k));
			s.active = DoomClient.mayEdit();
			addRenderableWidget(s);
		}
		int y = Math.min(height - 26, top + PER_COLUMN * ROW + 8);
		int third = (WIDE * 2 + 12 - 12) / 3;
		addRenderableWidget(Button.builder(Component.literal("< Page " + (page + 1) + " of " + pages + " >"), b -> {
			page = (page + 1) % pages;
			rebuildWidgets();
		}).bounds(left, y, third, 20).build());
		Button reset = Button.builder(Component.literal("All back to default"), b -> {
			if (ClientPlayNetworking.canSend(DoomNet.TuningEdit.TYPE)) ClientPlayNetworking.send(new DoomNet.TuningEdit("{}", true));
			DoomTuning.resetAll();
			rebuildWidgets();
		}).bounds(left + third + 6, y, third, 20).build();
		reset.active = DoomClient.mayEdit();
		addRenderableWidget(reset);
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(left + 2 * (third + 6), y, third, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(font, title, width / 2, 10, 0xFF8CFFAA);
		g.centeredText(font, DoomClient.mayEdit() ? "The server keeps these and sends them to everyone"
				: "Only the world's owner or an operator can change these", width / 2, 22, 0xFFB9C6D8);
	}

	@Override
	public void onClose() {
		if (DoomClient.mayEdit() && ClientPlayNetworking.canSend(DoomNet.TuningEdit.TYPE)) {
			JsonObject o = new JsonObject();
			for (DoomTuning.Num n : DoomTuning.all()) o.addProperty(n.key, n.get());
			ClientPlayNetworking.send(new DoomNet.TuningEdit(o.toString(), false));
		}
		super.onClose();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	private static final class Slider extends AbstractSliderButton {
		private final DoomTuning.Num n;

		Slider(int x, int y, DoomTuning.Num n) {
			super(x, y, WIDE, 20, Component.empty(), (n.get() - n.min) / (n.max - n.min));
			this.n = n;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(n.label + ": " + DoomTuning.format(n.get())));
		}

		@Override
		protected void applyValue() {
			double v = n.min + value * (n.max - n.min);
			n.set(Math.round(v / n.step) * n.step);
		}
	}
}
