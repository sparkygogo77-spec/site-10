package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.LanternRing;
import net.minecraft.resources.Identifier;

/** 🩸 BULLETWOUND: the one picture every wound, hole and chip is cut from: 16 tiles of 16 x 16 pixels ({@code tools/wound_textures.py} draws them). */
final class WoundTex {
	static final Identifier ID = LanternRing.id("textures/entity/wounds.png");
	static final int FLESH = 0, FRESH = 1, BONE = 2, BRAIN = 3, HOLE_DRY = 4, HOLE_BLOOD = 5, HOLE_HARD = 6, SPLAT = 7,
			WOOD = 8, STONE = 9, GLASS = 10, DIRT = 11, METAL = 12, CLOTH = 13, BRASS = 14, WHITE = 15;

	private WoundTex() {
	}

	/** A tile's corners in the picture {u0 v0 u1 v1}. */
	static float[] tile(int t) {
		float u = t % 4 / 4f, v = t / 4 / 4f, e = 0.0004f;
		return new float[] {u + e, v + e, u + 0.25f - e, v + 0.25f - e};
	}

	/** The middle of one pixel of a tile. */
	static float[] pixel(int t, int x, int y) {
		return new float[] {(t % 4 * 16 + Math.floorMod(x, 16) + 0.5f) / 64f, (t / 4 * 16 + Math.floorMod(y, 16) + 0.5f) / 64f};
	}
}
