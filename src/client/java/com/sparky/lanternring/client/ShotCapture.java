package com.sparky.lanternring.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

/** Grabs the game's frame as a plain Java picture, without saving anything to {@code screenshots/}. */
public final class ShotCapture {
	private ShotCapture() {
	}

	/** Takes the frame as it is drawn now (the HUD is in it; an open screen is too) and hands it over on the game thread. */
	public static void grab(Minecraft mc, Consumer<BufferedImage> then) {
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
			BufferedImage out;
			try (img) {
				out = toBuffered(img);
			}
			mc.execute(() -> then.accept(out));
		});
	}

	public static BufferedImage toBuffered(NativeImage img) {
		int w = img.getWidth(), h = img.getHeight();
		int[] px = img.getPixelsABGR();
		BufferedImage full = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		for (int i = 0; i < px.length; i++) {
			int p = px[i];
			full.setRGB(i % w, i / w, ((p & 0xFF) << 16) | (p & 0xFF00) | ((p >> 16) & 0xFF));
		}
		return full;
	}
}
