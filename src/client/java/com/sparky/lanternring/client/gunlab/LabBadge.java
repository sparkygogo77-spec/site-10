package com.sparky.lanternring.client.gunlab;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;

/**
 * 🧪 GUNLAB: a small flask in the top corner of a hotbar slot whose item has a lab of its own (J, 16 Dec: "mark it if it has a
 * special lab with an icon in its hotbar box in the corner"): green for a gun, gold for the ring. B opens it.
 */
public final class LabBadge {
	/** 5 x 6 pixels: a flask. */
	private static final String[] FLASK = {".###.", "..#..", "..#..", ".###.", "#####", "#####"};

	private LabBadge() {
	}

	public static void register() {
		HudElementRegistry.attachElementAfter(VanillaHudElements.HOTBAR, LanternRing.id("lab_badges"), (g, tick) -> draw(g, Minecraft.getInstance()));
	}

	static void draw(GuiGraphicsExtractor g, Minecraft mc) {
		if (mc.player == null || mc.player.isSpectator()) return;
		int x0 = g.guiWidth() / 2 - 91, y = g.guiHeight() - 22;
		for (int i = 0; i < 9; i++) {
			ItemStack s = mc.player.getInventory().getItem(i);
			String kind = LabScreen.special(s);
			if (kind == null) continue;
			// The slot's inside runs from x0 + 1 + i * 20 to 20 more; the flask sits in its top right corner, over the item.
			int x = x0 + 1 + i * 20 + 14, top = y + 2;
			int colour = kind.equals("gun") ? 0xFF4CFF8A : 0xFFFFC04A;
			g.fill(x - 1, top - 1, x + 6, top + 7, 0xC0101418);
			for (int r = 0; r < FLASK.length; r++) for (int c = 0; c < 5; c++) if (FLASK[r].charAt(c) == '#') g.fill(x + c, top + r, x + c + 1, top + r + 1, r >= 4 ? colour : 0xFFE6E9EE);
		}
	}
}
