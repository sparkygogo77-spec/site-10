package com.sparky.lanternring.feel;

/**
 * 🌬 FEEL's curves, kept free of the client so server tests can check them (J, 6 Dec: "if there is a change the
 * player needs to feel it ... fov changes or screen changes like wind streaks or tilting ... screen shaking to feel
 * weight of tall creatures"). Every response is an envelope (rise, hold, fall) times a strength 0-1.
 */
public final class FeelMath {
	private FeelMath() {
	}

	public static float clamp01(float t) {
		return t < 0f ? 0f : t > 1f ? 1f : t;
	}

	/** Smoothstep: eases in and out, flat at both ends (no snap). */
	public static float smooth(float t) {
		t = clamp01(t);
		return t * t * (3f - 2f * t);
	}

	/** 0 below {@code lo}, 1 above {@code hi}, eased between. */
	public static float byRange(float v, float lo, float hi) {
		if (hi <= lo) return v >= hi ? 1f : 0f;
		return smooth((v - lo) / (hi - lo));
	}

	/** An event's weight {@code age} ticks after it was posted: eases up over {@code in}, holds, eases down over {@code out}. */
	public static float envelope(float age, float in, float hold, float out) {
		if (age < 0f) return 0f;
		if (age < in) return smooth(age / in);
		age -= Math.max(0f, in);
		if (age < hold) return 1f;
		age -= Math.max(0f, hold);
		if (age < out) return 1f - smooth(age / out);
		return 0f;
	}

	/** How long an envelope lasts. */
	public static float life(float in, float hold, float out) {
		return Math.max(0f, in) + Math.max(0f, hold) + Math.max(0f, out);
	}

	/** A landing's strength from the height fallen: nothing under {@code min} blocks, full at {@code full}. */
	public static float fall(float blocks, float min, float full) {
		return byRange(blocks, min, full);
	}

	/**
	 * A tall creature's footfall felt {@code dist} blocks away: none under the height line or past the radius;
	 * heavier (taller) creatures shake harder, and it falls off with the square of the distance's closeness.
	 */
	public static float footfall(double dist, double radius, float height, float minHeight, float fullHeight) {
		if (height < minHeight || dist >= radius || radius <= 0) return 0f;
		float weight = 0.35f + 0.65f * byRange(height, minHeight, fullHeight);
		float near = 1f - (float) (Math.max(0, dist) / radius);
		return weight * near * near;
	}

	/** How strongly a blow is felt {@code dist} blocks from it: 1 at the spot, easing to nothing at {@code reach}. */
	public static float nearness(double dist, double reach) {
		if (reach <= 0 || dist >= reach) return 0f;
		float near = 1f - (float) (Math.max(0, dist) / reach);
		return near * near * (3 - 2 * near);
	}

	/** Shake noise in -1..1: three sines at unrelated rates, so it never reads as a clean wobble. */
	public static float shake(float t, int seed) {
		float a = seed * 1.618f;
		return (float) (0.6 * Math.sin(t * 1.9 + a) + 0.3 * Math.sin(t * 3.7 + a * 2.3) + 0.1 * Math.sin(t * 7.3 + a * 0.7));
	}

	/** J's water pieces: sizes snap to half blocks and are never smaller than half a block. */
	public static float halfBlock(double size) {
		return (float) Math.max(0.5, Math.round(size * 2) / 2.0);
	}

	/** Snap a coordinate to the half-block grid (water pieces sit on it, so they read as blocks). */
	public static double snapHalf(double v) {
		return Math.floor(v * 2) / 2.0;
	}

	/** Wind streaks' strength from speed in blocks a second. */
	public static float streaks(float bps, float start, float full) {
		return byRange(bps, start, full);
	}
}
