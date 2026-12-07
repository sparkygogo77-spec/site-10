package com.sparky.lanternring.body;

import org.joml.Vector3f;

/**
 * The player's box arm, written once (WEB3, J 6 Dec: "lets make sure we have the rectangle cube arm mapped properly
 * based on the ring placement currently"): where the arm is, where the worn ring sits, where a web-shooter sits, for
 * wide (4 px) and slim (3 px) arms. The ring, the shooter and every later hand item read their spots from here.
 * <p>
 * Arm-model pixels (1/16 block), right arm: x {@link #outer} (the back of the hand, the player's outside) to
 * {@link #INNER} (the palm side, toward the body), y {@link #TOP} (shoulder) to {@link #FIST} (the fist's punching
 * face), z -{@link #HALF_DEPTH}..{@link #HALF_DEPTH}. A left arm is the mirror in x.
 */
public final class ArmMap {
	/** The shoulder end and the fist's end face, pixels. */
	public static final float TOP = -2f, FIST = 10f;
	/** Half the arm's depth front to back, pixels. */
	public static final float HALF_DEPTH = 2f;
	/** The palm-side face of a right arm, pixels (the same for both arm types). */
	public static final float INNER = 1f;
	/** Where the worn ring's face sits along z (a little toward the front of the fist), pixels. */
	public static final float RING_Z = -0.5f;
	/** The wrist: the shooter's band runs over this span of the arm, pixels from the shoulder end. */
	public static final float WRIST_FROM = 5.6f, WRIST_TO = 8.4f;
	/** How far the band stands off the skin all round, pixels. */
	public static final float CUFF_GAP = 0.35f;
	/** The shooter's nozzle: its tip, past the band toward the fist, and how far it stands out of the palm side, pixels. */
	public static final float NOZZLE_TIP = 9.3f, NOZZLE_OUT = 1.1f;
	/** Third person in the world, blocks: the shoulder out from the body's middle, up from the feet (standing, crouched), and shoulder to fist. */
	public static final double SHOULDER_SIDE = 0.37, SHOULDER_UP = 1.375, SHOULDER_UP_CROUCHED = 1.235, REACH = 0.735;

	private ArmMap() {
	}

	/** The back-of-hand face of a right arm, pixels: -3 for a wide arm, -2 for a slim one. */
	public static float outer(boolean slim) {
		return slim ? -2f : -3f;
	}

	/** The arm's width, pixels (4 wide, 3 slim). */
	public static float width(boolean slim) {
		return INNER - outer(slim);
	}

	/** The arm box {x0, y0, z0, x1, y1, z1}, pixels, mirrored for a left arm. */
	public static float[] box(boolean slim, boolean left) {
		return mirror(new float[] {outer(slim), TOP, -HALF_DEPTH, INNER, FIST, HALF_DEPTH}, left);
	}

	/** The middle of the fist's end face along x, pixels, for a right arm (-1 wide, -0.5 slim); first person places the fist by it. */
	public static float fistMiddle(boolean slim) {
		return (outer(slim) + INNER) / 2f;
	}

	/** The middle of the fist's end face, pixels. */
	public static Vector3f fist(boolean slim, boolean left) {
		return new Vector3f(left ? -fistMiddle(slim) : fistMiddle(slim), FIST, 0f);
	}

	/**
	 * Where the worn ring sits: on the fist's end face, {@code inset} pixels in from the back of the hand (over the
	 * middle finger), a little toward the front.
	 */
	public static Vector3f ring(boolean slim, boolean left, float inset) {
		float x = outer(slim) + inset;
		return new Vector3f(left ? -x : x, FIST, RING_Z);
	}

	/** The shooter's band round the wrist {x0, y0, z0, x1, y1, z1}, pixels: the arm box over the wrist, stood off by the gap. */
	public static float[] cuff(boolean slim, boolean left) {
		return mirror(new float[] {outer(slim) - CUFF_GAP, WRIST_FROM, -HALF_DEPTH - CUFF_GAP, INNER + CUFF_GAP, WRIST_TO, HALF_DEPTH + CUFF_GAP}, left);
	}

	/** The nozzle's tip on the inside of the wrist (the palm side), where a line leaves the shooter, pixels. */
	public static Vector3f nozzle(boolean slim, boolean left) {
		float x = INNER + CUFF_GAP + NOZZLE_OUT * 0.6f;
		return new Vector3f(left ? -x : x, NOZZLE_TIP, 0f);
	}

	/** Which way the palm faces in arm space (+x for a right arm, -x for a left one): where the nozzle points out of. */
	public static Vector3f palm(boolean left) {
		return new Vector3f(left ? -1f : 1f, 0f, 0f);
	}

	private static float[] mirror(float[] b, boolean left) {
		if (!left) return b;
		return new float[] {-b[3], b[1], b[2], -b[0], b[4], b[5]};
	}
}
