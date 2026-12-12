package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/** Pictures of rounds' options, fetched from the Helper once and kept as textures while the game runs. */
public final class CoordPics {
	private record Pic(Identifier id, int w, int h) {
	}

	private static final Map<String, Pic> LOADED = new HashMap<>();
	private static final Map<String, Boolean> ASKED = new HashMap<>();
	private static int serial;

	private CoordPics() {
	}

	/** Draws the picture of `rel` inside the box (kept in proportion); asks for it the first time. Returns false while it is not there. */
	public static boolean draw(GuiGraphicsExtractor g, String rel, int x, int y, int w, int h) {
		if (rel == null || rel.isEmpty()) return false;
		Pic p = LOADED.get(rel);
		if (p == null) {
			if (ASKED.putIfAbsent(rel, true) == null) load(rel);
			return false;
		}
		double k = Math.min((double) w / p.w(), (double) h / p.h());
		int dw = Math.max(1, (int) (p.w() * k)), dh = Math.max(1, (int) (p.h() * k));
		int dx = x + (w - dw) / 2, dy = y + (h - dh) / 2;
		g.blit(p.id(), dx, dy, dx + dw, dy + dh, 0f, 1f, 0f, 1f);
		return true;
	}

	private static void load(String rel) {
		CoordHelper.file(rel).thenAccept(bytes -> {
			if (bytes.length == 0) return;
			Minecraft mc = Minecraft.getInstance();
			mc.execute(() -> {
				try {
					NativeImage img = NativeImage.read(bytes);
					Identifier id = Identifier.fromNamespaceAndPath("lanternring", "coordbook/pic" + (serial++));
					DynamicTexture tex = new DynamicTexture(() -> "coordbook " + rel, img);
					mc.getTextureManager().register(id, tex);
					LOADED.put(rel, new Pic(id, img.getWidth(), img.getHeight()));
				} catch (java.io.IOException | RuntimeException e) {
					// not a picture the game reads: leave the box empty
				}
			});
		});
	}
}
