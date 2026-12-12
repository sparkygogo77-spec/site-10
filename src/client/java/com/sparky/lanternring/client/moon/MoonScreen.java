package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.moon.MoonNet;
import com.sparky.lanternring.moon.MoonSettings;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** /moon settings: a slider for every number of the flight. Left: the trip and the moon. Right: how it looks and feels. */
public final class MoonScreen extends Screen {
	private static final int WIDE = 168, ROW = 24;

	public MoonScreen() {
		super(Component.literal("Moon flight"));
	}

	@Override
	protected void init() {
		List<MoonSettings.Value> world = new ArrayList<>(), view = new ArrayList<>();
		for (MoonSettings.Value v : MoonSettings.ALL.values()) {
			if (v == MoonSettings.GROUND_X || v == MoonSettings.GROUND_Z) continue;
			(v.world ? world : view).add(v);
		}
		int left = width / 2 - WIDE - 6, right = width / 2 + 6, top = 44;
		for (int i = 0; i < world.size(); i++) addRenderableWidget(new Slider(left, top + i * ROW, world.get(i)));
		for (int i = 0; i < view.size(); i++) addRenderableWidget(new Slider(right, top + i * ROW, view.get(i)));
		addRenderableWidget(Button.builder(ground(), b -> {
			var me = Minecraft.getInstance().player;
			if (me == null || !com.sparky.lanternring.moon.MoonWorld.is(me.level())) return;
			MoonSettings.GROUND_X.set(me.getBlockX());
			MoonSettings.GROUND_Z.set(me.getBlockZ());
			b.setMessage(ground());
		}).bounds(left, top + world.size() * ROW, WIDE, 20).build());
		int y = Math.min(height - 26, top + Math.max(world.size() + 1, view.size()) * ROW + 6);
		addRenderableWidget(Button.builder(Component.literal("Back to the usual"), b -> {
			for (MoonSettings.Value v : MoonSettings.ALL.values()) v.set(v.start);
			rebuildWidgets();
		}).bounds(left, y, WIDE, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose()).bounds(right, y, WIDE, 20).build());
	}

	private static Component ground() {
		var me = Minecraft.getInstance().player;
		boolean here = me != null && com.sparky.lanternring.moon.MoonWorld.is(me.level());
		return Component.literal((here ? "Land here instead of " : "Lands at ") + (int) MoonSettings.GROUND_X.get() + " " + (int) MoonSettings.GROUND_Z.get());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(font, title, width / 2, 12, 0xFFFFFFFF);
		g.centeredText(font, "The trip and the moon", width / 2 - WIDE / 2 - 6, 30, 0xFFB9C6D8);
		g.centeredText(font, "How it looks and feels", width / 2 + WIDE / 2 + 6, 30, 0xFFB9C6D8);
	}

	@Override
	public void onClose() {
		MoonSettings.save();
		if (ClientPlayNetworking.canSend(MoonNet.SettingsPayload.TYPE)) ClientPlayNetworking.send(MoonNet.SettingsPayload.now(false));
		super.onClose();
	}

	private static final class Slider extends AbstractSliderButton {
		private final MoonSettings.Value v;

		Slider(int x, int y, MoonSettings.Value v) {
			super(x, y, WIDE, 20, Component.empty(), (v.get() - v.min) / (v.max - v.min));
			this.v = v;
			updateMessage();
		}

		@Override
		protected void updateMessage() {
			setMessage(Component.literal(v.label + ": " + v.text()));
		}

		@Override
		protected void applyValue() {
			v.set(v.min + value * (v.max - v.min));
		}
	}
}
