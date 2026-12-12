package com.sparky.lanternring.client.wound;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.wound.Wounds;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** 🩸 BULLETWOUND: the count on screen J can ask for: wounds, holes, pieces, drops and rounds in the air, each beside its cap. */
public final class WoundHud {
	/** This player's own choices, in {@code config/lanternring-wounds.json} beside the Ring Lab's file. */
	private static final class Options {
		boolean count;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static Options options;

	private WoundHud() {
	}

	static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("wound_count"), WoundHud::extract);
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-wounds.json");
	}

	private static Options options() {
		if (options != null) return options;
		try {
			if (Files.exists(file())) options = GSON.fromJson(Files.readString(file()), Options.class);
		} catch (IOException | RuntimeException e) {
			LanternRing.LOGGER.warn("Couldn't read {}", file(), e);
		}
		return options == null ? options = new Options() : options;
	}

	public static boolean on() {
		return options().count;
	}

	public static void set(boolean on) {
		options().count = on;
		try {
			Files.writeString(file(), GSON.toJson(options));
		} catch (IOException e) {
			LanternRing.LOGGER.warn("Couldn't save {}", file(), e);
		}
	}

	/** The wounds on the bodies in front of the player. */
	private static int wounds(Minecraft mc) {
		Vec3 eye = mc.player.getEyePosition(), look = mc.player.getLookAngle();
		int n = 0;
		for (Entity e : mc.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity) || e == mc.player) continue;
			Vec3 d = e.position().add(0, e.getBbHeight() / 2, 0).subtract(eye);
			if (d.lengthSqr() < 96 * 96 && d.normalize().dot(look) > 0.55) n += Wounds.of(e).holes.size();
		}
		return n;
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (!on() || mc.player == null || mc.level == null) return;
		Component[] lines = {
				Component.translatable("hud.lanternring.wounds", wounds(mc)),
				Component.translatable("hud.lanternring.holes", Holes.count(), Holes.MAX),
				Component.translatable("hud.lanternring.pieces", Gibs.count(), Gibs.MAX),
				Component.translatable("hud.lanternring.drops", Drops.count(), Drops.MAX),
				Component.translatable("hud.lanternring.rounds", ShotFx.flying())};
		int w = 0;
		for (Component c : lines) w = Math.max(w, mc.font.width(c));
		g.pose().pushMatrix();
		g.pose().translate(4, 4);
		// Three quarters of the game's text, but always whole pixels.
		float scale = mc.getWindow().getGuiScale(), k = Math.max(1, Math.round(scale * 0.75f)) / scale;
		g.pose().scale(k, k);
		g.fill(-3, -3, w + 3, lines.length * 10 + 1, 0x80000000);
		for (int i = 0; i < lines.length; i++) g.text(mc.font, lines[i], 0, i * 10, 0xFFE8E8E8);
		g.pose().popMatrix();
	}
}
