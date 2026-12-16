package com.sparky.lanternring.client.gunlab;

import com.mojang.blaze3d.platform.NativeImage;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.gunbench.GunLooks;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * 🧪 GUNLAB: a camo is the gun's own picture painted over where it is dark metal or plastic (wood, brass, glass, sights and
 * anything lit keep their colour), the pixels' own light and shade kept, so every scratch and edge still shows. Made the first
 * time a gun is drawn in it and kept for the game.
 */
public final class Camos {
	private static final Map<String, Identifier> MADE = new HashMap<>();

	private Camos() {
	}

	/** The picture for this model in this camo, or null for its own. */
	public static Identifier texture(TexModel model, String camo) {
		if (camo == null || camo.isEmpty()) return null;
		GunLooks.Camo c = GunLooks.camo(camo);
		if (c == null || c.kind.equals("none")) return null;
		String key = model.id + "/" + camo;
		if (MADE.containsKey(key)) return MADE.get(key);
		Identifier id = null;
		try {
			id = make(model, c);
		} catch (Exception e) {
			LanternRing.LOGGER.warn("Couldn't paint {} in {}: {}", model.id, camo, e.toString());
		}
		MADE.put(key, id);
		return id;
	}

	private static Identifier make(TexModel model, GunLooks.Camo c) throws Exception {
		Minecraft mc = Minecraft.getInstance();
		NativeImage im;
		try (InputStream in = mc.getResourceManager().open(model.texture)) {
			im = NativeImage.read(in);
		}
		int w = im.getWidth(), h = im.getHeight();
		// Cells are in the gun's own pixels: a big picture (more pixels per block) gets bigger cells.
		float per = Math.max(1, w / 512f);
		for (int y = 0; y < h; y++) {
			for (int x = 0; x < w; x++) {
				int argb = im.getPixel(x, y);
				if ((argb >>> 24) == 0) continue;
				int r = argb >> 16 & 255, g = argb >> 8 & 255, b = argb & 255, hi = Math.max(r, Math.max(g, b)), lo = Math.min(r, Math.min(g, b));
				float sat = hi == 0 ? 0 : (hi - lo) / (float) hi, val = hi / 255f;
				if (sat > 0.24f || val > 0.66f) continue;
				float lum = (0.3f * r + 0.59f * g + 0.11f * b) / 255f, shade = Mth.clamp(lum / 0.2f, 0.45f, 1.7f);
				int rgb = paint(c, x / per, y / per, lum);
				int pr = Mth.clamp((int) ((rgb >> 16 & 255) * shade), 0, 255), pg = Mth.clamp((int) ((rgb >> 8 & 255) * shade), 0, 255), pb = Mth.clamp((int) ((rgb & 255) * shade), 0, 255);
				im.setPixel(x, y, argb & 0xFF000000 | pr << 16 | pg << 8 | pb);
			}
		}
		Identifier id = LanternRing.id("camo/" + model.id + "_" + c.id.toLowerCase(Locale.ROOT));
		mc.getTextureManager().register(id, new DynamicTexture(() -> "lanternring camo " + c.id, im));
		return id;
	}

	/** The camo's colour at a pixel of the picture. */
	static int paint(GunLooks.Camo c, float x, float y, float lum) {
		int cell = Math.max(1, c.cell);
		int cx = Mth.floor(x / cell), cy = Mth.floor(y / cell);
		return switch (c.kind) {
			case "solid" -> c.rgb(0);
			case "metal" -> lerp(c.rgb(1), c.rgb(0), Mth.clamp(lum * 3.2f, 0, 1));
			case "blocks" -> c.rgb(Math.min(3, (int) ((noise(cx / 3f, cy / 3f) * 0.75f + hash(cx, cy) * 0.25f) * 4)));
			case "pixels" -> c.rgb(Math.min(3, (int) ((noise(cx / 4f, cy / 4f) * 0.55f + hash(cx, cy) * 0.45f) * 4)));
			case "stripes" -> {
				float v = Mth.sin((x * 0.35f + y) / cell + noise(x / 40f, y / 40f) * 4);
				yield c.rgb(v > 0.55f ? 1 : v < -0.7f ? 2 : 0);
			}
			case "veins" -> Math.abs(noise(x / cell, y / cell) - 0.5f) < 0.035f ? c.rgb(1) : c.rgb(0);
			case "scales" -> {
				float fx = x / cell - cx - 0.5f + ((cy & 1) == 0 ? 0 : 0.5f), fy = y / cell - cy;
				fx -= Mth.floor(fx + 0.5f);
				float d = fx * fx + fy * fy * 0.8f;
				yield c.rgb(d > 0.32f ? 2 : d > 0.2f ? 0 : 1);
			}
			case "weave" -> c.rgb(((cx + cy) & 1) == 0 ? (Mth.floor(x) % 2 == 0 ? 0 : 1) : (Mth.floor(y) % 2 == 0 ? 0 : 1));
			default -> c.rgb(0);
		};
	}

	private static int lerp(int a, int b, float t) {
		int r = (int) Mth.lerp(t, a >> 16 & 255, b >> 16 & 255), g = (int) Mth.lerp(t, a >> 8 & 255, b >> 8 & 255), bl = (int) Mth.lerp(t, a & 255, b & 255);
		return r << 16 | g << 8 | bl;
	}

	private static float hash(int x, int y) {
		int h = x * 374761393 + y * 668265263;
		h = (h ^ h >>> 13) * 1274126177;
		return ((h ^ h >>> 16) & 0xFFFF) / 65535f;
	}

	/** Smooth value noise, 0 to 1. */
	private static float noise(float x, float y) {
		int ix = Mth.floor(x), iy = Mth.floor(y);
		float fx = x - ix, fy = y - iy, sx = fx * fx * (3 - 2 * fx), sy = fy * fy * (3 - 2 * fy);
		return Mth.lerp(sy, Mth.lerp(sx, hash(ix, iy), hash(ix + 1, iy)), Mth.lerp(sx, hash(ix, iy + 1), hash(ix + 1, iy + 1)));
	}

	/** Swatch colour for the lab's buttons. */
	public static int swatch(GunLooks.Camo c, int i) {
		return c.colors.isEmpty() ? 0x404040 : c.rgb(i);
	}
}
