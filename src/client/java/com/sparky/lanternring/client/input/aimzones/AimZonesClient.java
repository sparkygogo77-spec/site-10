package com.sparky.lanternring.client.input.aimzones;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.trees.rip.TreeRipClient;
import com.sparky.lanternring.input.aimzones.AimZones;
import com.sparky.lanternring.trees.rip.RipTuning;
import com.sparky.lanternring.trees.rip.TreeRip;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;

/**
 * 🎯 AIM ZONES, client: his own zone sizes (saved in config/lanternring-aimzones.json, sent to the server on joining and on
 * every change), the key that opens the Aim zones screen (U), and the zones drawn on his view while he plays: faint rings
 * round the crosshair, the one he is in lit and named (Rip, Throw at, Doom), so he sees which part of his view does what.
 */
public final class AimZonesClient {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static final int TREE = 0xFF6FE08A, MOB = 0xFFFF7A5C, DIM = 0x66FFFFFF;
	private static AimZones.Sizes sizes = AimZones.Sizes.DEFAULT;
	private static KeyMapping key;
	/** What a click would mean now (worked out every other tick). */
	private static AimZones.Target now = AimZones.Target.NONE;
	private static double nowDist = 10;
	private static int clock;

	private AimZonesClient() {
	}

	public static void register(KeyMapping.Category category) {
		load();
		AimZones.clientSizes = p -> sizes;
		key = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.lanternring.aim_zones", InputConstants.Type.KEYBOARD, InputConstants.KEY_U, category));
		ClientTickEvents.END_CLIENT_TICK.register(AimZonesClient::tick);
		ClientPlayConnectionEvents.JOIN.register((h, s, mc) -> send());
		HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, LanternRing.id("aim_zones"), AimZonesClient::extract);
	}

	public static AimZones.Sizes sizes() {
		return sizes;
	}

	/** New sizes: kept, saved and sent. */
	public static void set(AimZones.Sizes s) {
		sizes = s.clamp();
		save();
		send();
	}

	public static AimZones.Target now() {
		return now;
	}

	public static double nowDistance() {
		return nowDist;
	}

	private static void send() {
		if (ClientPlayNetworking.canSend(AimZones.ZonesPayload.TYPE)) ClientPlayNetworking.send(AimZones.ZonesPayload.of(sizes));
	}

	private static void tick(Minecraft mc) {
		while (key.consumeClick()) if (mc.gui.screen() == null) mc.setScreenAndShow(new AimZoneScreen(null));
		LocalPlayer p = mc.player;
		if (p == null || mc.level == null) {
			now = AimZones.Target.NONE;
			return;
		}
		if (++clock % 2 != 0) return;
		boolean screen = mc.gui.screen() instanceof AimZoneScreen;
		if (sizes.overlay() == 0 && !screen) {
			now = AimZones.Target.NONE;
			return;
		}
		now = AimZones.resolve(p, mc.level, sizes);
		if (now.log() != null) nowDist = Math.max(1, Math.sqrt(now.log().distToCenterSqr(p.getEyePosition())));
		else if (now.mob() != null) nowDist = now.mob().distanceTo(p);
		else nowDist = 10;
	}

	/** Screen pixels per radian off the crosshair (for a GUI {@code h} pixels high). */
	public static double pxPerRad(Minecraft mc, int h) {
		double half = Math.toRadians(mc.options.fov().get() / 2.0);
		return h / 2.0 / Math.tan(half);
	}

	/** The mob zone's ring radius in pixels. */
	public static int mobRing(Minecraft mc, int h, float deg) {
		double half = Math.toRadians(mc.options.fov().get() / 2.0);
		return (int) Math.round(Math.tan(Math.toRadians(Math.min(deg, 89))) / Math.tan(half) * h / 2);
	}

	/** The tree zone's ring radius in pixels, for a tree {@code dist} blocks away. */
	public static int treeRing(Minecraft mc, int h, float grab, double dist) {
		double half = Math.toRadians(mc.options.fov().get() / 2.0);
		return (int) Math.round(grab / Math.max(1, dist) / Math.tan(half) * h / 2);
	}

	/** A ring of dots round (cx, cy). */
	public static void ring(GuiGraphicsExtractor g, int cx, int cy, int r, int argb, int dot) {
		if (r < 2) return;
		int n = Mth.clamp((int) (r * 0.9), 24, 220);
		for (int i = 0; i < n; i++) {
			double a = i * Math.PI * 2 / n;
			int x = cx + (int) Math.round(Math.cos(a) * r), y = cy + (int) Math.round(Math.sin(a) * r);
			g.fill(x, y, x + dot, y + dot, argb);
		}
	}

	private static int alpha(int argb, float a) {
		return Math.round(((argb >>> 24) & 0xFF) * a) << 24 | argb & 0xFFFFFF;
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		if (p == null || mc.gui.screen() instanceof AimZoneScreen || sizes.overlay() == 0) return;
		if (!mc.options.getCameraType().isFirstPerson() || !RipTuning.POWER.on() || !TreeRip.canUse(p)) return;
		int w = g.guiWidth(), h = g.guiHeight(), cx = w / 2, cy = h / 2;
		boolean all = sizes.overlay() == 2;
		boolean holding = TreeRipClient.ownHeld > 0;
		AimZones.Target t = now;
		// The mob zone: lit with a mob in it (the throw goes there, or a power that claims it fires).
		boolean mob = t.kind() == AimZones.Kind.MOB && t.mob() != null;
		if (all || mob && holding) {
			int r = mobRing(mc, h, sizes.mobDeg());
			ring(g, cx, cy, r, mob ? alpha(MOB, 0.85f) : alpha(DIM, 0.5f), 1);
			if (mob) g.centeredText(mc.font, holding ? "Throw at " + t.mob().getName().getString() : t.mob().getName().getString(), cx, cy + r + 4, alpha(MOB, 0.9f));
		}
		// The tree zone, sized for the tree it found (or ten blocks out).
		boolean tree = t.kind() == AimZones.Kind.TREE;
		if (all || tree) {
			int r = Math.max(3, treeRing(mc, h, sizes.treeGrab(), tree ? nowDist : 10));
			ring(g, cx, cy, r, tree ? alpha(TREE, 0.85f) : alpha(DIM, 0.4f), 1);
			if (tree) g.centeredText(mc.font, t.off() > 0 ? "Rip (" + String.format(java.util.Locale.ROOT, "%.1f", t.off()) + " off)" : "Rip", cx, cy - r - 12, alpha(TREE, 0.9f));
		}
	}

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve("lanternring-aimzones.json");
	}

	private static void load() {
		Path f = file();
		if (!Files.exists(f)) return;
		try (Reader r = Files.newBufferedReader(f)) {
			AimZones.Sizes s = GSON.fromJson(r, AimZones.Sizes.class);
			if (s != null) sizes = s.clamp();
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't read {}", f, e);
		}
	}

	private static void save() {
		try (Writer w = Files.newBufferedWriter(file())) {
			GSON.toJson(sizes, w);
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't save {}", file(), e);
		}
	}
}
