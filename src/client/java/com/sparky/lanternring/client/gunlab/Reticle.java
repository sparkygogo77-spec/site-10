package com.sparky.lanternring.client.gunlab;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * 🧪 GUNLAB: J's own reticle, made in the B lab (J, 16 Dec: "make a menu that lets me customize my reticle"). The designs are
 * in {@code reticles.json}, the same file the Builder reads, so both draw the same thing; his choices are in
 * {@code config/lanternring-reticle.json}. While a gun is held it replaces the spread ticks; with "without a gun" on it
 * replaces the game's own crosshair too. Lunar Client's crosshair is Lunar's: turn it off in Lunar (Mods, Crosshair).
 */
public final class Reticle {
	public static final class Element {
		public String type = "dot";
		public float r, x, y, w, h;
		public float[] from, to, at;
		public int segments;
		public boolean gap;
	}

	public static final class Design {
		public String id = "", name = "";
		public List<Element> elements = List.of();
	}

	/** What he picked. Colours are #rrggbb. */
	public static final class Settings {
		public boolean on = true, outline = true, dynamic = true, hide_aiming = true, without_gun = false;
		public String design = "ticks", color = "#ffffff";
		public float opacity = 0.9f, size = 1, thickness = 1, gap = 2, glow = 0;

		public int rgb() {
			try {
				return Integer.parseInt(color.substring(1), 16);
			} catch (RuntimeException e) {
				return 0xFFFFFF;
			}
		}
	}

	private static final class File {
		List<Design> designs;
		List<String> colors;
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	public static volatile Path file = Path.of("config", "lanternring-reticle.json");
	private static final Map<String, Design> DESIGNS = new LinkedHashMap<>();
	private static final List<String> COLORS = new ArrayList<>();
	private static Settings settings;

	static {
		try (InputStream in = Reticle.class.getResourceAsStream("/assets/lanternring/reticles.json")) {
			File f = GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), File.class);
			for (Design d : f.designs) DESIGNS.put(d.id, d);
			COLORS.addAll(f.colors);
		} catch (Exception e) {
			throw new IllegalStateException("reticles.json", e);
		}
	}

	private Reticle() {
	}

	public static List<Design> designs() {
		return new ArrayList<>(DESIGNS.values());
	}

	public static List<String> colors() {
		return COLORS;
	}

	public static Settings get() {
		if (settings == null) {
			settings = new Settings();
			if (Files.exists(file)) {
				try (Reader r = Files.newBufferedReader(file)) {
					Settings s = GSON.fromJson(r, Settings.class);
					if (s != null) settings = s;
				} catch (Exception ignored) {
					/* a broken file: start fresh */
				}
			}
		}
		return settings;
	}

	public static void save() {
		try {
			Files.createDirectories(file.getParent());
			try (Writer w = Files.newBufferedWriter(file)) {
				GSON.toJson(get(), w);
			}
		} catch (Exception ignored) {
			/* nowhere to write: it lasts the game */
		}
	}

	/** A copy of the settings as JSON words (for the note the lab writes). */
	public static JsonObject json() {
		return GSON.toJsonTree(get()).getAsJsonObject();
	}

	/**
	 * Draws his reticle at the middle of the screen. {@code spread}: how far the rounds may stray, in screen pixels, opening a
	 * dynamic one; {@code aim}: 0 at the hip to 1 down the sights. False when it is off (the caller draws its own).
	 */
	public static boolean draw(GuiGraphicsExtractor g, int spread, float aim, boolean gun) {
		Settings s = get();
		if (!s.on || !gun && !s.without_gun) return false;
		if (s.hide_aiming && aim >= 0.5f) return true;
		float fade = s.hide_aiming ? 1 - Math.max(0, aim) * 2 : 1;
		draw(g, g.guiWidth() / 2, g.guiHeight() / 2, DESIGNS.getOrDefault(s.design, DESIGNS.values().iterator().next()), s, s.dynamic && gun ? spread : 0, Mth.clamp(fade, 0, 1));
		return true;
	}

	/** One design at {@code (cx, cy)} with these settings: the lab's preview cells use it too. */
	public static void draw(GuiGraphicsExtractor g, int cx, int cy, Design d, Settings s, int spread, float fade) {
		int a = Mth.clamp((int) (255 * s.opacity * fade), 0, 255);
		if (a == 0) return;
		int rgb = s.rgb(), colour = a << 24 | rgb, dark = (int) (a * 0.55f) << 24;
		int t = Math.max(1, Math.round(s.thickness));
		if (s.glow > 0) {
			int ga = Mth.clamp((int) (a * 0.22f * s.glow), 0, 255) << 24 | rgb;
			for (Element e : d.elements) shape(g, cx, cy, e, s, spread, t + 2 + Math.round(s.glow), ga);
		}
		if (s.outline) for (Element e : d.elements) shape(g, cx, cy, e, s, spread, t + 2, dark);
		for (Element e : d.elements) shape(g, cx, cy, e, s, spread, t, colour);
	}

	private static void shape(GuiGraphicsExtractor g, int cx, int cy, Element e, Settings s, int spread, int t, int colour) {
		float k = s.size, open = e.gap ? s.gap + spread : 0;
		switch (e.type) {
			case "dot" -> {
				float ax = e.at == null ? 0 : e.at[0] * k, ay = e.at == null ? 0 : e.at[1] * k;
				float r = Math.max(0.5f, e.r * k) + (t - 1) * 0.5f;
				disc(g, cx + ax, cy + ay, r, colour);
			}
			case "ring" -> {
				float r = e.r * k + (e.gap ? open : 0);
				int steps = Math.max(24, (int) (r * 7));
				for (int i = 0; i < steps; i++) {
					double ang = i * Mth.TWO_PI / steps;
					if (e.segments > 0 && (int) (i * e.segments * 2 / (float) steps) % 2 == 1) continue;
					dot(g, cx + (float) Math.cos(ang) * r, cy + (float) Math.sin(ang) * r, t, colour);
				}
			}
			case "box" -> {
				int x0 = Math.round(cx + e.x * k), y0 = Math.round(cy + e.y * k);
				int x1 = Math.round(cx + (e.x + e.w) * k), y1 = Math.round(cy + (e.y + e.h) * k);
				int pad = (t - 1) / 2;
				g.fill(x0 - pad, y0 - pad, Math.max(x1, x0 + 1) + pad, Math.max(y1, y0 + 1) + pad, colour);
			}
			default -> {
				float x1 = e.from[0] * k, y1 = e.from[1] * k, x2 = e.to[0] * k, y2 = e.to[1] * k;
				if (open != 0) {
					// Pushed out from the middle along the way it points.
					float mx = (x1 + x2) / 2, my = (y1 + y2) / 2, len = (float) Math.sqrt(mx * mx + my * my);
					if (len > 0.01f) {
						float ox = mx / len * open, oy = my / len * open;
						x1 += ox;
						x2 += ox;
						y1 += oy;
						y2 += oy;
					}
				}
				line(g, cx + x1, cy + y1, cx + x2, cy + y2, t, colour);
			}
		}
	}

	private static void line(GuiGraphicsExtractor g, float x1, float y1, float x2, float y2, int t, int colour) {
		if (Math.abs(x1 - x2) < 0.01f || Math.abs(y1 - y2) < 0.01f) {
			// Straight: one box, the thickness across it.
			int pad = (t - 1) / 2;
			int ax = Math.round(Math.min(x1, x2)), bx = Math.round(Math.max(x1, x2)), ay = Math.round(Math.min(y1, y2)), by = Math.round(Math.max(y1, y2));
			g.fill(ax - pad, ay - pad, bx + 1 + (t - 1 - pad), by + 1 + (t - 1 - pad), colour);
			return;
		}
		int steps = (int) Math.ceil(Math.max(Math.abs(x2 - x1), Math.abs(y2 - y1)));
		for (int i = 0; i <= steps; i++) {
			float f = i / (float) steps;
			dot(g, Mth.lerp(f, x1, x2), Mth.lerp(f, y1, y2), t, colour);
		}
	}

	private static void dot(GuiGraphicsExtractor g, float x, float y, int t, int colour) {
		int pad = (t - 1) / 2, ix = Math.round(x) - pad, iy = Math.round(y) - pad;
		g.fill(ix, iy, ix + t, iy + t, colour);
	}

	private static void disc(GuiGraphicsExtractor g, float x, float y, float r, int colour) {
		int px = Math.round(x), py = Math.round(y);
		if (r < 1) {
			g.fill(px, py, px + 1, py + 1, colour);
			return;
		}
		int ri = (int) Math.floor(r);
		for (int dy = -ri; dy <= ri; dy++) {
			int half = (int) Math.floor(Math.sqrt(Math.max(0, r * r - dy * dy)) + 0.25f);
			g.fill(px - half, py + dy, px + half + 1, py + dy + 1, colour);
		}
	}
}
