package com.sparky.lanternring.moon;

/**
 * The flight between a world and its moon as pure maths, so the server, every client and the tests agree on it. A trip
 * is one number, {@code p}, from 0 (just past the build height) to 1 (feet on the other ground). Two heights come from
 * it: where the player really is in blocks, and how far away the two globes look. They are the same number near the
 * ground at either end and let go of each other in the haze, which is why nothing out there can ever be reached: the
 * globes answer to {@code p}, never to where you steer.
 */
public final class MoonPath {
	/** The land below is all haze (and stops being drawn) here, and the globe comes out of it here. */
	public static final double HAZE_IN = 0.085, HAZE_OUT = 0.17;
	/** The climb ends; the worlds swap; the trip waits here if the far ground is not ready; the real descent starts. */
	public static final double LEAVE = 0.26, SWAP = 0.5, HOLD = 0.8, DESCENT = 0.88;

	/** Globe sizes in blocks, far bigger than anything loaded and small enough to see them curve. */
	public static final double EARTH_RADIUS = 60000, MOON_RADIUS = 20000;
	/** How far the globe left behind ends up, in its own radii: what hangs in the other sky. */
	public static final double FAR = 20;

	private MoonPath() {
	}

	public static double clamp01(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}

	public static double smooth(double a, double b, double v) {
		double t = clamp01((v - a) / (b - a));
		return t * t * (3 - 2 * t);
	}

	/** How high the climb goes above where it started (blocks), never faster than about 7 blocks a tick. */
	public static double climb(int ticks) {
		return Math.min(1400, 3.6 * LEAVE * ticks);
	}

	/** Blocks above the starting height at {@code p}. */
	public static double rise(double p, int ticks) {
		double s = clamp01(p / LEAVE);
		return climb(ticks) * (0.15 * s + 0.85 * s * s);
	}

	/** Height above the landing spot where the void is flown and the descent starts. */
	public static double dropHeight(int ticks) {
		return Math.max(110, Math.min(300, 1.4 * (1 - DESCENT) * ticks));
	}

	/**
	 * Real blocks above the landing spot at {@code p}. Soft: slower and slower to 0. Hard (🌙 MOONFLIGHT2, J 15 Dec: "come
	 * down with the momentum"): out of the hover, faster and faster, and he hits the ground at full speed.
	 */
	public static double drop(double p, int ticks) {
		double q = clamp01((p - DESCENT) / (1 - DESCENT)), h = MoonSettings.HARD.get();
		return dropHeight(ticks) * ((1 - h) * (1 - q) * (1 - q) + h * (1 - Math.pow(q, HARD_POW)));
	}

	/** How sharply a hard landing speeds up: 1.8 = about 1.8 times the average speed at the moment he hits. */
	public static final double HARD_POW = 1.8;

	/** The parts of the trip, for the line along the top of the screen. */
	public static final String[] PHASES = {"Climb", "Void", "Arrival", "Landing"};

	public static int phase(double p) {
		return p < LEAVE ? 0 : p < 0.68 ? 1 : p < DESCENT ? 2 : 3;
	}

	/**
	 * How fast the trip runs this tick against its set length: sprint speeds it up, sneak slows it to half. Only from
	 * just after leaving to just before the last drop, so the start and the landing stay the same for everybody.
	 */
	public static double pace(double p, boolean sprint, boolean sneak) {
		if (p < 0.02 || p > DESCENT - 0.015) return 1;
		if (sneak) return 0.5;
		return sprint ? MoonSettings.BOOST.get() : 1;
	}

	/** Cubic Hermite from (0, a) with slope da to (1, b) with slope db. */
	private static double hermite(double t, double a, double da, double b, double db) {
		double t2 = t * t, t3 = t2 * t;
		return a * (2 * t3 - 3 * t2 + 1) + da * (t3 - 2 * t2 + t) + b * (3 * t2 - 2 * t3) + db * (t3 - t2);
	}

	/**
	 * How high above the globe being left the player seems to be. Real blocks at first; then it runs away from him.
	 *
	 * @param ground how far above its ground he started
	 * @param shrink 0 = leaves it evenly; 1 = it shrinks fast early while nothing ahead grows (the stronger illusion)
	 */
	public static double leftAltitude(double p, int ticks, double ground, double radius, double shrink) {
		double p0 = HAZE_IN, p1 = 0.74 - 0.16 * clamp01(shrink), far = radius * FAR;
		if (p <= p0) return ground + rise(p, ticks);
		if (p >= p1) return far * (1 + 0.1 * (p - 1));
		double a = ground + rise(p0, ticks), e = 1e-4;
		double slope = (Math.log(ground + rise(p0 + e, ticks)) - Math.log(a)) / e;
		return Math.exp(hermite((p - p0) / (p1 - p0), Math.log(a), slope * (p1 - p0), Math.log(far * (1 + 0.1 * (p1 - 1))), 0.1 * (p1 - p0)));
	}

	/** How high above the globe ahead he seems to be: hardly nearer until the last third, then all at once, then real blocks. */
	public static double aheadAltitude(double p, int ticks, double radius, double shrink) {
		double p0 = 0.56 + 0.08 * clamp01(shrink), near = radius * FAR * 0.62;
		double start = radius * FAR;
		if (p <= p0) return start * Math.pow(near / start, p / p0);
		if (p >= DESCENT) return drop(p, ticks);
		double span = DESCENT - p0, b = dropHeight(ticks);
		// The slope the drop starts with (log of height per unit of p): -2 soft, 0 hard (a hard drop leaves the hover level).
		double s0 = Math.log(near / start) / p0, s1 = -2 * (1 - MoonSettings.HARD.get()) / (1 - DESCENT);
		return Math.exp(hermite((p - p0) / span, Math.log(near), s0 * span, Math.log(b), s1 * span));
	}

	/** Half the width of a globe in the sky, in degrees, from {@code altitude} blocks above it. */
	public static double apparentRadius(double altitude, double radius) {
		return Math.toDegrees(Math.asin(radius / (radius + Math.max(0, altitude))));
	}

	/** 0 to 1: how much haze hides the globe being left (and the land on it) at {@code p}. */
	public static double hazeLeft(double p) {
		return p < HAZE_IN ? smooth(0.015, 0.07, p) : 1 - smooth(HAZE_IN, HAZE_OUT, p);
	}

	/** 0 to 1: the same for the globe ahead, round the moment its real land takes over. */
	public static double hazeAhead(double p) {
		return p < DESCENT ? smooth(0.825, 0.862, p) : 1 - smooth(DESCENT, 0.925, p);
	}

	/** The moon has no air: its own glare hides only so much. */
	public static double glareOnly(double haze) {
		return haze * 0.72;
	}

	/** The real land is drawn only where the haze hides the change. */
	public static boolean landHidden(double p) {
		return p > 0.074 && p < 0.872;
	}

	/** 0 in a blue sky, 1 in black space, when the world at this end has air. */
	public static double space(double p, boolean airLeft, boolean airAhead) {
		double s = airLeft ? smooth(0.04, 0.2, p) : 1;
		return airAhead ? Math.min(s, 1 - smooth(0.78, 0.9, p)) : s;
	}

	/** 0 to 1: how quiet the world is. */
	public static double hush(double p, boolean airLeft, boolean airAhead) {
		double a = airLeft ? smooth(0.03, 0.2, p) : smooth(0, 0.05, p), b = smooth(airAhead ? 0.82 : 0.9, 0.98, p);
		return Math.min(a, 1 - b);
	}

	/**
	 * Landing spot {@code index} of a landing ground {@code chunks} wide: blocks from its middle. The spots go round like
	 * the seeds of a sunflower, so each is a little apart from every other and the middle stays free for the beacon.
	 */
	public static int[] spot(int index, int chunks) {
		double half = chunks * 8 - 3;
		int n = spots(chunks), k = Math.floorMod(index, n);
		// Step through the seeds so that players who arrive one after another are not neighbours on a line.
		k = Math.floorMod(k * 7, n);
		double inner = 9, r = Math.sqrt(inner * inner + (half * half - inner * inner) * (k + 0.5) / n), a = k * 2.399963229728653;
		return new int[] {(int) Math.round(Math.cos(a) * r), (int) Math.round(Math.sin(a) * r)};
	}

	/** How many separate spots a landing ground holds (never a multiple of 7, so the stepping above reaches all of them). */
	public static int spots(int chunks) {
		double half = chunks * 8 - 3;
		int n = (int) Math.max(8, Math.min(250, Math.PI * half * half / 110));
		return n % 7 == 0 ? n + 1 : n;
	}
}
