package com.sparky.lanternring.slide;

/**
 * The Titanfall slide's numbers (J, 6 Dec: "TITANFALL EMPULSE slide movement and momentum"), all in blocks a tick.
 * Crouch while sprinting: you drop into a slide a little faster than your sprint that slowly bleeds off, faster
 * uphill and slower (or gaining) downhill. Jump out of it: the speed is kept and a push is added (the slide-hop), the
 * air does not eat it, and landing with crouch still held slides on at that speed, so hops build momentum.
 * Pure maths so a server test can check it; the slide itself runs on the client (SlideSlamClient).
 */
public final class SlidePhysics {
	/** A sprint's speed over the ground (vanilla: 0.13 push a tick over 0.546 ground drag, 5.6 b/s). */
	public static final double SPRINT = 0.286;
	/** Dropping into a slide: this much faster than you came in (BELIEVED, tune in play). */
	public static final double ENTRY = 1.3;
	/** Kept each tick on flat ground. */
	public static final double FRICTION = 0.98;
	/** Speed gained per block dropped (and lost per block climbed). */
	public static final double SLOPE = 0.08;
	/** The slide ends under this (a walk is 0.13). */
	public static final double END = 0.12;
	/** Jumping out adds this. */
	public static final double HOP_PUSH = 0.06;
	/** The fastest a slide or a slide-hop goes (18 b/s). */
	public static final double MOST = 0.9;
	/** The least speed that starts a slide. */
	public static final double START = 0.2;
	/** After a slide-hop the air keeps this much a tick sideways (vanilla air keeps 0.91). */
	public static final double AIR_KEEP = 0.99;

	private SlidePhysics() {
	}

	/** The speed a slide starts at, coming in at {@code speed}. */
	public static double entry(double speed) {
		return Math.min(MOST, Math.max(speed, SPRINT) * ENTRY);
	}

	/** One tick of sliding: {@code dy} is how far you went up (negative: down) last tick. */
	public static double step(double speed, double dy) {
		return Math.max(0, Math.min(MOST, speed * FRICTION - dy * SLOPE));
	}

	public static boolean ends(double speed) {
		return speed < END;
	}

	/** Jumping out of a slide keeps the speed and adds a push. */
	public static double hop(double speed) {
		return Math.min(MOST, speed + HOP_PUSH);
	}
}
