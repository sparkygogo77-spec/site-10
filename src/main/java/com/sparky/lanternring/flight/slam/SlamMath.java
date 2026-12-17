package com.sparky.lanternring.flight.slam;

/** 🛬 FLYSLAM: the plain sums of the grab-fly mode (no game classes, so they can be checked on their own). */
public final class SlamMath {
	/** What a slam into something that will not give does, by speed. */
	public static final int PIN = 0, CRUSH = 1, SPLATTER = 2, BREAK = 3;
	public static final String[] TIER_NAMES = {"pin", "crush", "splatter", "break"};

	private SlamMath() {
	}

	public static int tier(double speed, double crush, double splatter, double brk) {
		if (speed >= brk) return BREAK;
		if (speed >= splatter) return SPLATTER;
		if (speed >= crush) return CRUSH;
		return PIN;
	}

	/** Degrees below level the way (dx, dy, dz) is going: 90 straight down, negative going up. */
	public static double diveAngle(double dx, double dy, double dz) {
		double flat = Math.sqrt(dx * dx + dz * dz);
		return Math.toDegrees(Math.atan2(-dy, flat));
	}

	/** Steep and fast enough into the ground to bury the body rather than drag it. */
	public static boolean burrows(double angle, double speed, double steep, double fastEnough) {
		return angle >= steep && speed >= fastEnough;
	}

	/** How deep a body goes in, blocks. */
	public static double burrowDepth(double speed, double perSpeed, double most) {
		return Math.max(1.5, Math.min(most, speed * perSpeed));
	}

	/**
	 * How long a body left in the ground lies paralysed, ticks: the base for a zombie's 20 health, longer for weaker ones and
	 * shorter for stronger (by the square root), times the kind's own number, longer for each slam tier.
	 */
	public static int paralyse(int base, double maxHealth, double kind, int tier, double perTier) {
		double strength = Math.max(0.25, Math.min(2.2, Math.sqrt(20.0 / Math.max(1, maxHealth))));
		return (int) Math.round(base * strength * Math.max(0, kind) * (1 + Math.max(0, tier) * perTier));
	}

	/** Hardness one tick at this speed can break (0 for not moving). */
	public static double budget(double speed, double power) {
		return Math.max(0, speed) * power;
	}

	/** What a broken block costs: its hardness and a little for being there at all. */
	public static double cost(float hardness) {
		return 0.3 + Math.max(0, hardness);
	}
}
