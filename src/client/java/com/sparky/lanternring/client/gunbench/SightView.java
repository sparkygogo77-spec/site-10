package com.sparky.lanternring.client.gunbench;

import com.sparky.lanternring.client.wound.GunKick;
import com.sparky.lanternring.client.zombies.GunInput;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunTuner;
import com.sparky.lanternring.zombies.GunSpec;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 🔧 GUNBENCH: what the eye sees with a gun up. From the hip four ticks stand as wide as the rounds may stray; down the sights
 * they are gone and the gun's own sight is all there is; through a scope the view is a pixel-edged round of glass with its own
 * hairs, which jumps with the kick.
 */
public final class SightView {
	/** The scope is at the eye past this much of the way up. */
	public static final float AT_EYE = 0.82f;

	private SightView() {
	}

	public static void register() {
		HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, was -> new Cross(was));
	}

	/** Your gun's numbers now, or null without one. */
	public static GunSpec held(Minecraft mc) {
		return mc.player == null ? null : GunClient.spec(mc.player.getMainHandItem());
	}

	/** A scope fills the view now. */
	public static boolean scoped(Minecraft mc, float partial) {
		if (mc.player == null || !mc.options.getCameraType().isFirstPerson() || GunInput.aim(partial) < AT_EYE) return false;
		ItemStack stack = mc.player.getMainHandItem();
		GunSpec s = GunClient.spec(stack);
		return s != null && GunDraw.sight(s, GunBuild.of(stack)).scope();
	}

	private record Cross(HudElement was) implements HudElement {
		@Override
		public void extractRenderState(GuiGraphicsExtractor g, DeltaTracker delta) {
			Minecraft mc = Minecraft.getInstance();
			GunSpec s = held(mc);
			if (s == null || mc.player.isSpectator() || !mc.options.getCameraType().isFirstPerson()) {
				// 🧪 GUNLAB: his own reticle in place of the game's, when he set it so.
				boolean own = mc.player != null && !mc.player.isSpectator() && mc.options.getCameraType().isFirstPerson() && mc.gui.screen() == null
						&& com.sparky.lanternring.client.gunlab.Reticle.draw(g, 0, 0, false);
				if (!own) was.extractRenderState(g, delta);
				return;
			}
			float partial = delta.getGameTimeDeltaPartialTick(false), aim = GunInput.aim(partial);
			if (scoped(mc, partial)) scope(g, s, GunBuild.of(mc.player.getMainHandItem()), partial);
			else if (!com.sparky.lanternring.client.gunlab.Reticle.draw(g, spread(g, mc, s, aim), aim, true) && aim < 0.5f) ticks(g, mc, s, aim);
		}
	}

	/** 🧪 GUNLAB: how far the rounds may stray now, in screen pixels from the middle. */
	public static int spread(GuiGraphicsExtractor g, Minecraft mc, GunSpec s, float aim) {
		double half = Math.toRadians(mc.options.fov().get() * GunInput.fov() / 2);
		return Mth.clamp((int) Math.round(Math.tan(Math.toRadians(GunTuner.spread(mc.player, s, aim, GunKick.heat()))) / Math.tan(half) * g.guiHeight() / 2), 1, g.guiHeight() / 4);
	}

	private static void ticks(GuiGraphicsExtractor g, Minecraft mc, GunSpec s, float aim) {
		int w = g.guiWidth(), h = g.guiHeight(), x = w / 2, y = h / 2;
		double half = Math.toRadians(mc.options.fov().get() * GunInput.fov() / 2);
		int gap = Mth.clamp((int) Math.round(Math.tan(Math.toRadians(GunTuner.spread(mc.player, s, aim, GunKick.heat()))) / Math.tan(half) * h / 2), 1, h / 4);
		int a = (int) (230 * (1 - aim * 2)) << 24;
		if (a == 0) return;
		// 🎯 GUNFEEL (J, 16 Dec): one crosshair, always dead centre (nothing sways it), in the shape and colour set in the Ring Lab.
		com.sparky.lanternring.client.LabSettings lab = com.sparky.lanternring.client.LabSettings.get();
		int rgb = lab.reticleColour.rgb();
		if (rgb < 0) rgb = laserRgb(mc);
		if (lab.reticle != com.sparky.lanternring.client.LabSettings.Reticle.TICKS) {
			reticle(g, lab.reticle, x, y, gap, a | rgb, (int) ((a >>> 24) * 0.45f) << 24);
			return;
		}
		int white = a | rgb, dark = (int) ((a >>> 24) * 0.45f) << 24;
		g.fill(x - gap - 5, y, x - gap - 1, y + 1, white);
		g.fill(x + gap + 2, y, x + gap + 6, y + 1, white);
		g.fill(x, y - gap - 5, x + 1, y - gap - 1, white);
		g.fill(x, y + gap + 2, x + 1, y + gap + 6, white);
		g.fill(x - gap - 5, y + 1, x - gap - 1, y + 2, dark);
		g.fill(x + gap + 2, y + 1, x + gap + 6, y + 2, dark);
		g.fill(x + 1, y - gap - 5, x + 2, y - gap - 1, dark);
		g.fill(x + 1, y + gap + 2, x + 2, y + gap + 6, dark);
		g.fill(x, y, x + 1, y + 1, white);
	}

	/** The laser's colour on the gun in hand, white without one. */
	private static int laserRgb(Minecraft mc) {
		GunBuild b = GunBuild.of(mc.player.getMainHandItem());
		com.sparky.lanternring.gunbench.GunParts.Part p = com.sparky.lanternring.gunbench.GunParts.byId(b.parts().getOrDefault("laser", ""));
		return p == null ? 0xFFFFFF : p.rgb() & 0xFFFFFF;
	}

	/** One pixel with a dark shadow under and right of it. */
	private static void px(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1, int c, int dark) {
		g.fill(x0 + 1, y0 + 1, x1 + 1, y1 + 1, dark);
		g.fill(x0, y0, x1, y1, c);
	}

	/** 🎯 GUNFEEL: the other reticles; {@code gap} opens with the rounds' stray as the ticks do. */
	private static void reticle(GuiGraphicsExtractor g, com.sparky.lanternring.client.LabSettings.Reticle r, int x, int y, int gap, int c, int dark) {
		switch (r) {
			case DOT -> px(g, x - 1, y - 1, x + 2, y + 2, c, dark);
			case DOT_RING -> {
				px(g, x, y, x + 1, y + 1, c, dark);
				ring(g, x, y, Math.max(5, gap + 4), c, dark);
			}
			case CIRCLE -> ring(g, x, y, Math.max(4, gap + 3), c, dark);
			case CHEVRON -> {
				for (int i = 0; i < 5; i++) {
					px(g, x - i, y + i, x - i + 1, y + i + 1, c, dark);
					px(g, x + i, y + i, x + i + 1, y + i + 1, c, dark);
				}
			}
			case T_CROSS -> {
				px(g, x - gap - 6, y, x - gap - 1, y + 1, c, dark);
				px(g, x + gap + 2, y, x + gap + 7, y + 1, c, dark);
				px(g, x, y + gap + 2, x + 1, y + gap + 7, c, dark);
				px(g, x, y, x + 1, y + 1, c, dark);
			}
			case BRACKETS -> {
				int d = Math.max(4, gap + 3);
				for (int sx = -1; sx <= 1; sx += 2)
					for (int sy = -1; sy <= 1; sy += 2) {
						int cx = x + sx * d, cy = y + sy * d;
						px(g, Math.min(cx, cx - sx * 3), cy, Math.max(cx, cx - sx * 3) + 1, cy + 1, c, dark);
						px(g, cx, Math.min(cy, cy - sy * 3), cx + 1, Math.max(cy, cy - sy * 3) + 1, c, dark);
					}
				px(g, x, y, x + 1, y + 1, c, dark);
			}
			case PLUS -> {
				px(g, x - 2, y, x + 3, y + 1, c, dark);
				px(g, x, y - 2, x + 1, y + 3, c, dark);
			}
			case DIAMOND -> {
				int d = Math.max(3, gap + 2);
				for (int i = 0; i <= d; i++) {
					px(g, x - d + i, y - i, x - d + i + 1, y - i + 1, c, dark);
					px(g, x + d - i, y - i, x + d - i + 1, y - i + 1, c, dark);
					px(g, x - d + i, y + i, x - d + i + 1, y + i + 1, c, dark);
					px(g, x + d - i, y + i, x + d - i + 1, y + i + 1, c, dark);
				}
			}
			case X_CROSS -> {
				for (int i = gap + 2; i < gap + 6; i++) {
					px(g, x - i, y - i, x - i + 1, y - i + 1, c, dark);
					px(g, x + i, y - i, x + i + 1, y - i + 1, c, dark);
					px(g, x - i, y + i, x - i + 1, y + i + 1, c, dark);
					px(g, x + i, y + i, x + i + 1, y + i + 1, c, dark);
				}
				px(g, x, y, x + 1, y + 1, c, dark);
			}
			case TRIANGLE -> {
				for (int i = 0; i < 5; i++) {
					px(g, x - i, y + i, x - i + 1, y + i + 1, c, dark);
					px(g, x + i, y + i, x + i + 1, y + i + 1, c, dark);
				}
				px(g, x - 4, y + 4, x + 5, y + 5, c, dark);
			}
			case CROSS_DOT -> {
				px(g, x - gap - 7, y, x - gap - 2, y + 1, c, dark);
				px(g, x + gap + 3, y, x + gap + 8, y + 1, c, dark);
				px(g, x, y - gap - 7, x + 1, y - gap - 2, c, dark);
				px(g, x, y + gap + 3, x + 1, y + gap + 8, c, dark);
				px(g, x - 1, y - 1, x + 2, y + 2, c, dark);
			}
			default -> {
			}
		}
	}

	/** A pixel ring of radius r round x, y. */
	private static void ring(GuiGraphicsExtractor g, int x, int y, int r, int c, int dark) {
		int steps = Math.max(16, r * 8);
		int lx = Integer.MIN_VALUE, ly = 0;
		for (int i = 0; i < steps; i++) {
			double t = i * Math.PI * 2 / steps;
			int px = x + (int) Math.round(Math.cos(t) * r), py = y + (int) Math.round(Math.sin(t) * r);
			if (px == lx && py == ly) continue;
			px(g, px, py, px + 1, py + 1, c, dark);
			lx = px;
			ly = py;
		}
	}

	/** Black all round, a round opening with stepped edges, the tube's rim inside it, the hairs on the spot the round goes to. */
	private static void scope(GuiGraphicsExtractor g, GunSpec s, GunBuild b, float partial) {
		int w = g.guiWidth(), h = g.guiHeight(), step = Math.max(2, h / 90);
		// The kick throws the picture off the eye for a moment; the hairs stay true.
		int cx = w / 2 + Math.round(GunKick.sideways() * h * 0.004f), cy = h / 2 + Math.round(GunKick.upward() * h * 0.006f);
		float r = h * 0.45f;
		for (int y = 0; y < h; y += step) {
			float dy = y + step / 2f - cy, d2 = r * r - dy * dy;
			if (d2 <= 0) {
				g.fill(0, y, w, Math.min(h, y + step), 0xFF000000);
				continue;
			}
			int half = Math.round((float) Math.sqrt(d2) / step) * step;
			g.fill(0, y, cx - half, Math.min(h, y + step), 0xFF000000);
			g.fill(cx + half, y, w, Math.min(h, y + step), 0xFF000000);
			// The rim's shade, three steps deep.
			for (int i = 0; i < 3; i++) {
				int c = (170 - i * 55) << 24;
				g.fill(cx - half + i * step, y, cx - half + (i + 1) * step, Math.min(h, y + step), c);
				g.fill(cx + half - (i + 1) * step, y, cx + half - i * step, Math.min(h, y + step), c);
			}
		}
		int x = w / 2, y = h / 2, reach = Math.round(r) - 3 * step, black = 0xE0101010;
		boolean fine = GunDraw.sight(s, b).part().equals("sight3");
		int thick = fine ? 1 : 3, from = fine ? 4 : reach / 2;
		g.fill(x - reach, y - thick / 2, x - from, y - thick / 2 + thick, black);
		g.fill(x + from + 1, y - thick / 2, x + reach, y - thick / 2 + thick, black);
		g.fill(x - thick / 2, y + from + 1, x - thick / 2 + thick, y + reach, black);
		if (fine) g.fill(x, y - reach, x + 1, y - from, black);
		else {
			// Thin hairs inside the posts.
			g.fill(x - from, y, x - 3, y + 1, black);
			g.fill(x + 4, y, x + from, y + 1, black);
			g.fill(x, y + 4, x + 1, y + from, black);
		}
		for (int i = 1; i <= 5; i++) {
			int d = Math.round(reach * i / 11f), t = i % 2 == 0 ? 3 : 2;
			g.fill(x - d, y - t, x - d + 1, y + t + 1, black);
			g.fill(x + d, y - t, x + d + 1, y + t + 1, black);
			g.fill(x - t, y + d, x + t + 1, y + d + 1, black);
		}
		g.fill(x, y, x + 1, y + 1, 0xFFFF3020);
		String zoom = String.format(java.util.Locale.ROOT, s.zoom == Math.rint(s.zoom) ? "%.0fx" : "%.1fx", s.zoom);
		g.text(Minecraft.getInstance().font, zoom, x + Math.round(reach * 0.5f), y + Math.round(reach * 0.62f), 0xC0303030, false);
	}
}
