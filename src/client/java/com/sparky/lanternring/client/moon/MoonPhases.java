package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.moon.MoonPath;
import com.sparky.lanternring.moon.MoonSettings;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * 🌙 MOONFLIGHT2: the four parts of the trip along the top of the screen (J 15 Dec: "make it shorter so i can
 * differentiate the phases easier"): Climb · Void · Arrival · Landing, the one he is in lit, a thin line of how far,
 * and the keys that work right now. Fades in as he sets off and out once he stands.
 */
final class MoonPhases {
	private static double p = -1;
	private static float shown;

	private MoonPhases() {
	}

	static void tick(double now) {
		if (now >= 0) p = now;
		shown += ((now >= 0 && now < 0.995 ? 1 : 0) - shown) * 0.15f;
	}

	static void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		if (shown < 0.02f || p < 0 || !MoonSettings.PHASES.on()) return;
		Font font = mc.font;
		int a = (int) (shown * 255) << 24, phase = MoonPath.phase(p);
		String[] names = MoonPath.PHASES;
		String gap = "   ";
		int total = 0;
		for (int i = 0; i < names.length; i++) total += font.width(names[i]) + (i > 0 ? font.width(gap) : 0);
		int x = (g.guiWidth() - total) / 2, y = 30;
		g.fill(x - 6, y - 4, x + total + 6, y + 16, (int) (shown * 0x70) << 24);
		for (int i = 0; i < names.length; i++) {
			if (i > 0) x += font.width(gap);
			int c = i == phase ? 0xFFFFFF : i < phase ? 0x7FA08C : 0x6A6F78;
			g.text(font, names[i], x, y, a | c, true);
			if (i == phase) g.fill(x, y + 10, x + font.width(names[i]), y + 11, a | 0x9CFFB4);
			x += font.width(names[i]);
		}
		// How far, end to end.
		int left = (g.guiWidth() - total) / 2, w = total;
		g.fill(left, y + 13, left + w, y + 14, (int) (shown * 0x60) << 24 | 0x303030);
		g.fill(left, y + 13, left + (int) (w * Math.min(1, p)), y + 14, a | 0xD8F5FF);
		String keys = phase == 3 ? "Steer: WASD   Hold on" : "Steer: WASD   Faster: sprint   Slower: sneak";
		if (p > MoonPath.DESCENT + 0.08) keys = "Brace";
		g.text(font, keys, (g.guiWidth() - font.width(keys)) / 2, y + 18, (int) (shown * 0xB0) << 24 | 0xC8CCD2, true);
	}
}
