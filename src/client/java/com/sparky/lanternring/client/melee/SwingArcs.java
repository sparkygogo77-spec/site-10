package com.sparky.lanternring.client.melee;

import net.minecraft.util.Mth;

/**
 * 🗡 SWORDARMS: the shape of each sword pattern in time, shared by the first-person arm, the pose others see and the trail, so
 * all three make the same move. A swing goes rest → cocked (wound up) → through (the cut, fast) → follow (carried on) → rest.
 * Patterns are BODIES' order (SwordCatch.Swing): 0 right to left, 1 left to right, 2 overhead.
 */
public final class SwingArcs {
	/** Where in the swing (0-1) it is cocked, through, and done following. */
	public static final float COCK = 0.18f, THROUGH = 0.55f, FOLLOW = 0.78f;

	/**
	 * First person, for a right hand: {tx, ty, tz (blocks, x right, y up, -z ahead), rx, ry, rz (degrees)} at cocked, through
	 * and follow.
	 */
	private static final float[][][] FIRST = {
			// Right to left: pulled out to the right, blade laid over flat, then cut across to the left.
			{{0.2f, 0.1f, 0.06f, 8, 40, -55}, {-0.55f, 0.02f, -0.18f, -10, -25, -80}, {-0.48f, -0.14f, -0.08f, -18, -20, -70}},
			// Left to right: a backhand from across the body.
			{{-0.44f, 0.16f, -0.06f, 10, -30, -90}, {0.36f, -0.08f, -0.24f, -14, 55, -70}, {0.3f, -0.2f, -0.1f, -20, 40, -60}},
			// Overhead: up and back over the shoulder, then straight down through.
			{{-0.08f, 0.34f, 0.18f, 58, -10, -14}, {-0.12f, -0.3f, -0.3f, -76, -6, -10}, {-0.1f, -0.34f, -0.14f, -60, 0, -6}}};

	/**
	 * Third person, the sword arm (right): {xRot, yRot, zRot, body yRot, body xRot} at cocked, through, follow, in radians.
	 */
	private static final float[][][] THIRD = {
			{{-1.65f, 0.75f, 0.35f, 0.38f, 0}, {-1.45f, -0.95f, -0.2f, -0.45f, 0.05f}, {-1.0f, -0.7f, -0.1f, -0.3f, 0.05f}},
			{{-1.5f, -0.95f, -0.25f, -0.4f, 0}, {-1.6f, 0.8f, 0.3f, 0.36f, 0.05f}, {-1.05f, 0.6f, 0.15f, 0.25f, 0.05f}},
			{{-2.95f, -0.12f, 0.05f, 0.05f, -0.12f}, {-0.55f, -0.12f, 0, 0, 0.28f}, {-0.35f, -0.1f, 0, 0, 0.2f}}};

	/** Test pictures only: every swing (and the quick knife) held at this point, 0-1; below 0, the game's own timing. */
	public static float pin = -1, pinKnife = -1;

	private SwingArcs() {
	}

	/** How far through its swing a player is: the game's own swing, or the pin. */
	public static float swing(net.minecraft.world.entity.LivingEntity e, float partial) {
		return pin >= 0 ? pin : e.getSwingAnimation(partial);
	}

	private static float smooth(float x) {
		x = Mth.clamp(x, 0, 1);
		return x * x * (3 - 2 * x);
	}

	/** Which keyframes it is between at {@code p} and how far: {from, to, k}, -1 for rest. */
	private static float[] span(float p) {
		if (p <= 0 || p >= 1) return new float[] {-1, -1, 0};
		if (p < COCK) return new float[] {-1, 0, 1 - (1 - p / COCK) * (1 - p / COCK)};
		if (p < THROUGH) {
			// The cut itself: slow out of the wind-up, fastest in the middle.
			return new float[] {0, 1, smooth((p - COCK) / (THROUGH - COCK))};
		}
		if (p < FOLLOW) return new float[] {1, 2, smooth((p - THROUGH) / (FOLLOW - THROUGH))};
		return new float[] {2, -1, smooth((p - FOLLOW) / (1 - FOLLOW))};
	}

	private static float[] blend(float[][] keys, float p, int n) {
		float[] s = span(p), out = new float[n];
		float[] a = s[0] < 0 ? null : keys[(int) s[0]], b = s[1] < 0 ? null : keys[(int) s[1]];
		for (int i = 0; i < n; i++) out[i] = Mth.lerp(s[2], a == null ? 0 : a[i], b == null ? 0 : b[i]);
		return out;
	}

	/** First person: {tx, ty, tz, rx, ry, rz} for pattern {@code pattern} at swing {@code p} (0-1), a right hand. */
	public static float[] first(int pattern, float p) {
		return blend(FIRST[Math.floorMod(pattern, 3)], p, 6);
	}

	/** Third person: {arm xRot, yRot, zRot, body yRot, body xRot} as offsets from the arm at rest, and how much it holds (0-1). */
	public static float[] third(int pattern, float p) {
		return blend(THIRD[Math.floorMod(pattern, 3)], p, 5);
	}

	/** How much of the swing is in the pose at {@code p} (0 at rest, 1 through the middle). */
	public static float weight(float p) {
		if (p <= 0 || p >= 1) return 0;
		if (p < COCK) return p / COCK;
		if (p > FOLLOW) return 1 - smooth((p - FOLLOW) / (1 - FOLLOW));
		return 1;
	}

	/**
	 * The trail: the blade's angle along its arc at {@code p}, 0 cocked and 1 through (it only moves in between), for the cut's
	 * own fast part. Below 0 it has not started.
	 */
	public static float cut(float p) {
		if (p < COCK) return -1;
		// The cut proper (0 to 1), then a quarter more carried on into the follow-through.
		float k = smooth((p - COCK) / (THROUGH - COCK));
		return p <= THROUGH ? k : 1 + 0.25f * Math.min(1, (p - THROUGH) / (FOLLOW - THROUGH));
	}

	/** The arc each pattern sweeps: {start angle, end angle} in degrees in its plane, and whether that plane is upright. */
	public static float[] arc(int pattern) {
		return switch (Math.floorMod(pattern, 3)) {
			case 0 -> new float[] {75, -85, 0};
			case 1 -> new float[] {-75, 85, 0};
			default -> new float[] {80, -50, 1};
		};
	}
}
