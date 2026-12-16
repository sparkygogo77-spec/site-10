package com.sparky.lanternring.speed;

/**
 * ⚡ SUPERSPEED (J, 16 Dec: "give me super speed attempt"): the maths of the run, with no game classes, so a plain javac
 * check answers in a second. Speeds are blocks a second (b/s) unless a name says "perTick"; time is in ticks (20 a second).
 */
public final class SpeedMath {
	/** Vanilla's sprint on flat ground, blocks a second: where super speed starts from. */
	public static final double SPRINT_BPS = 5.6;

	private SpeedMath() {
	}

	public static double clamp(double v, double lo, double hi) {
		return v < lo ? lo : v > hi ? hi : v;
	}

	public static double lerp(double t, double a, double b) {
		return a + (b - a) * t;
	}

	/** 0..1 eased both ends. */
	public static double smooth(double t) {
		t = clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	/**
	 * One tick of the build-up (0..1). Running with the key held climbs to 1 in {@code buildSeconds}; running without it
	 * settles on {@code cruise} (climbing as fast, easing down half as fast); not running drops it in {@code brakeSeconds}.
	 */
	public static double build(double build, boolean running, boolean holding, double cruise, double buildSeconds, double brakeSeconds) {
		double up = 1.0 / Math.max(1, buildSeconds * 20), down = 1.0 / Math.max(1, brakeSeconds * 20);
		if (!running) return Math.max(0, build - down);
		double goal = holding ? 1 : clamp(cruise, 0, 1);
		if (build < goal) return Math.min(goal, build + up);
		return Math.max(goal, build - up * 0.5);
	}

	/** The run's speed for a build-up (b/s): from a sprint to the top, quick at first and easing into the top. */
	public static double speed(double build, double topBps) {
		double t = clamp(build, 0, 1);
		double eased = 1 - (1 - t) * (1 - t);
		return SPRINT_BPS + (Math.max(SPRINT_BPS, topBps) - SPRINT_BPS) * eased;
	}

	/** The build-up that runs at this speed (the inverse of {@link #speed}). */
	public static double buildFor(double bps, double topBps) {
		double span = Math.max(1e-6, Math.max(SPRINT_BPS, topBps) - SPRINT_BPS);
		double eased = clamp((bps - SPRINT_BPS) / span, 0, 1);
		return 1 - Math.sqrt(1 - eased);
	}

	/**
	 * Chunks: the fastest you may run (b/s) when the first chunk not yet loaded ahead is {@code ahead} blocks away, so
	 * there is always {@code leadSeconds} of loaded ground in front of you. Never under a sprint.
	 */
	public static double chunkCap(double ahead, double leadSeconds) {
		if (Double.isInfinite(ahead)) return Double.POSITIVE_INFINITY;
		return Math.max(SPRINT_BPS, ahead / Math.max(0.05, leadSeconds));
	}

	/**
	 * How many ticks the world takes per tick of yours (1 = normal): {@code worldPercent} at the top, from {@code slowFrom}
	 * (share of the top speed) up.
	 */
	public static int worldPeriod(double share, double slowFrom, double worldPercent) {
		if (worldPercent >= 99.5 || share < slowFrom) return 1;
		double t = slowFrom >= 1 ? 1 : clamp((share - slowFrom) / (1 - slowFrom), 0, 1);
		double pct = lerp(smooth(t), 100, clamp(worldPercent, 5, 100));
		return (int) clamp(Math.round(100 / pct), 1, 20);
	}

	/** A render partial tick for something that ticks once every {@code period} ticks, {@code phase} ticks after its last. */
	public static float stretchedPartial(float partial, int period, int phase) {
		if (period <= 1) return partial;
		return (float) clamp((phase + partial) / period, 0, 1);
	}

	/** Whether something ticks this tick when the world near it runs once every {@code period} ticks. */
	public static boolean ticksNow(long gameTime, int id, int period) {
		return period <= 1 || Math.floorMod(gameTime + id, period) == 0;
	}

	/** Ticks since its last tick (see {@link #ticksNow}). */
	public static int phase(long gameTime, int id, int period) {
		return period <= 1 ? 0 : Math.floorMod(gameTime + id, period);
	}

	/** A mob hit at {@code perTick} blocks a tick: {horizontal, up} speed it flies off with. {@code launch} 1 = normal. */
	public static double[] knock(double perTick, double launch) {
		double h = clamp(perTick * 0.55 * launch, 0.4, 5.0);
		double up = clamp(0.35 + perTick * 0.22 * launch, 0.3, 2.2);
		return new double[] {h, up};
	}

	/** Damage (half hearts) of a hit: {@code heartsAtTop} hearts at the top speed, less below it. */
	public static double hitDamage(double bps, double hitFrom, double topBps, double heartsAtTop) {
		if (bps < hitFrom) return 0;
		double t = clamp((bps - hitFrom) / Math.max(1, topBps - hitFrom), 0, 1);
		return 2 * heartsAtTop * (0.25 + 0.75 * t);
	}

	/** Brake: this tick's speed (b/s) when stopping from {@code bps}, so the top speed stops in {@code seconds}. */
	public static double brake(double bps, double topBps, double seconds) {
		double step = Math.max(SPRINT_BPS, topBps) / Math.max(1, seconds * 20);
		return Math.max(0, bps - step);
	}

	/** How far (blocks) a stop from {@code bps} slides with {@link #brake} (the run moves each tick, then slows). */
	public static double stopDistance(double bps, double topBps, double seconds) {
		double d = 0;
		for (int i = 0; i < 400 && bps > 0; i++) {
			bps = brake(bps, topBps, seconds);
			d += bps / 20;
		}
		return d;
	}

	/** Wall run: the speed up the wall (blocks a tick) for a run of {@code bps}, {@code climb} the share turned upward. */
	public static double wallClimb(double bps, double climb) {
		return clamp(bps / 20 * climb, 0.25, 2.5);
	}

	/** Food: how much of the movement's hunger a run at {@code bps} costs, so a second of super speed costs a second of sprint. */
	public static double hungerScale(double bps) {
		return bps <= SPRINT_BPS ? 1 : SPRINT_BPS / bps;
	}

	/** Lean into a turn: degrees of roll for a turn of {@code yawPerTick} degrees at a share of the top speed. */
	public static double lean(double yawPerTick, double share, double leanMax) {
		return clamp(-yawPerTick * 0.6 * share, -leanMax, leanMax);
	}
}
