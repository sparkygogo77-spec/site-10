package com.sparky.lanternring.moon;

/**
 * The moon's ground as pure maths: highlands, flat dark seas, craters of every size with rims and peaks, winding
 * rilles, lava tubes with skylights. The chunk generator builds blocks from it and the sky draws the far globe from the
 * same numbers, so the crater he sees from space is the one he can walk into. It is one moon: the same in every world.
 */
public final class MoonTerrain {
	public static final int BASE = 72;
	/** The landing ground is gentle out to here and blends into the land by there. */
	private static final double PAD_IN = 62, PAD_OUT = 150;
	private static final int SEED = 0x4D4F4F4E;

	/** One column of the moon. */
	public static final class Column {
		/** Height of the top solid block, unrounded. */
		public double height;
		/** 0 bright highland .. 1 dark sea. */
		public double mare;
		/** -1 .. 1: darker or lighter ground (crater rays, fresh rims, old dust). */
		public double tone;
		/** Lava tube here: its middle height and half size, or size 0. */
		public double tubeY, tubeSize;
		/** A skylight opens the tube to the sky. */
		public boolean skylight;
	}

	private MoonTerrain() {
	}

	// ---- noise ----

	public static int hash(int x, int z, int salt) {
		int h = x * 0x27D4EB2D ^ z * 0x165667B1 ^ (salt + SEED) * 0x9E3779B1;
		h = (h ^ h >>> 15) * 0x85EBCA6B;
		h = (h ^ h >>> 13) * 0xC2B2AE35;
		return h ^ h >>> 16;
	}

	/** 0 to 1 for a whole-number place. */
	public static double rnd(int x, int z, int salt) {
		return (hash(x, z, salt) >>> 8) / (double) (1 << 24);
	}

	private static final double[] GX = new double[16], GZ = new double[16];

	static {
		for (int i = 0; i < 16; i++) {
			GX[i] = Math.cos(i * Math.PI / 8 + 0.2) * 1.5;
			GZ[i] = Math.sin(i * Math.PI / 8 + 0.2) * 1.5;
		}
	}

	private static double grad(int x, int z, int salt, double dx, double dz) {
		int h = hash(x, z, salt) & 15;
		return GX[h] * dx + GZ[h] * dz;
	}

	/** Smooth gradient noise, about -1 to 1. */
	public static double noise(double x, double z, int salt) {
		int ix = (int) Math.floor(x), iz = (int) Math.floor(z);
		double fx = x - ix, fz = z - iz;
		double u = fx * fx * fx * (fx * (fx * 6 - 15) + 10), v = fz * fz * fz * (fz * (fz * 6 - 15) + 10);
		double a = grad(ix, iz, salt, fx, fz), b = grad(ix + 1, iz, salt, fx - 1, fz);
		double c = grad(ix, iz + 1, salt, fx, fz - 1), d = grad(ix + 1, iz + 1, salt, fx - 1, fz - 1);
		return (a + (b - a) * u) + ((c + (d - c) * u) - (a + (b - a) * u)) * v;
	}

	private static double fbm(double x, double z, int octaves, int salt) {
		double sum = 0, amp = 0.5, norm = 0;
		for (int i = 0; i < octaves; i++) {
			sum += noise(x, z, salt + i * 31) * amp;
			norm += amp;
			amp *= 0.5;
			x = x * 2.03 + 17.1;
			z = z * 2.03 - 9.7;
		}
		return sum / norm;
	}

	// ---- craters ----

	/** Cell size, smallest and largest radius, chance of one in a cell. Only the last few matter up close. */
	private static final double[][] CRATERS = {
			{11000, 900, 3200, 0.55}, {1900, 260, 620, 0.5}, {620, 70, 210, 0.62}, {250, 28, 82, 0.6}, {104, 12, 34, 0.55}, {44, 5, 13, 0.5}, {20, 2.2, 5.2, 0.35}};

	/** Adds every crater that reaches this place. {@code coarse}: skip those smaller than it, for far-away maps. */
	private static void craters(Column c, double x, double z, double coarse) {
		for (int s = 0; s < CRATERS.length; s++) {
			double[] k = CRATERS[s];
			if (k[2] * 1.5 < coarse) break;
			double cell = k[0];
			int cx = (int) Math.floor(x / cell), cz = (int) Math.floor(z / cell);
			for (int i = cx - 1; i <= cx + 1; i++) {
				for (int j = cz - 1; j <= cz + 1; j++) {
					if (rnd(i, j, 100 + s) > k[3] * (1 - 0.6 * c.mare)) continue;
					double px = (i + rnd(i, j, 200 + s)) * cell, pz = (j + rnd(i, j, 300 + s)) * cell;
					double t = rnd(i, j, 400 + s);
					double r = k[1] + (k[2] - k[1]) * t * t;
					double dx = x - px, dz = z - pz;
					double reach = r * 2.6;
					if (dx * dx + dz * dz > reach * reach) continue;
					// A wobble in the rim, so no crater is a clean circle.
					double ang = Math.atan2(dz, dx);
					double wob = 1 + 0.035 * Math.sin(ang * 3 + t * 40) + 0.02 * Math.sin(ang * 5 + t * 90);
					double d = Math.sqrt(dx * dx + dz * dz) / (r * wob);
					double age = rnd(i, j, 500 + s);
					double deep = Math.min(34, 0.42 * Math.pow(r, 0.86)) * (1 - 0.55 * age);
					double rim = deep * 0.34;
					if (d < 1) {
						double bowl = -deep + (deep + rim) * Math.pow(d, r > 60 ? 4.5 : 2.4);
						if (r > 70) {
							double peak = Math.max(0, 1 - d / 0.2);
							bowl += deep * 0.62 * peak * peak * (3 - 2 * peak);
							// Stepped walls on the big ones.
							if (d > 0.62) bowl += Math.sin((d - 0.62) * 50) * Math.min(0.9, deep * 0.03);
						}
						c.height += bowl;
						c.tone += (1 - age) * 0.35 * d * d - (d < 0.75 ? 0.12 : 0);
					} else {
						double f = Math.max(0, 1 - (d - 1) / 0.75);
						c.height += rim * f * f;
						if (age < 0.28) {
							// Young craters throw bright rays.
							double ray = Math.pow(Math.abs(Math.sin(ang * (3 + (hash(i, j, 600) & 3)) + t * 30)), 7);
							c.tone += (0.4 * f + 0.45 * ray * Math.max(0, 1 - (d - 1) / 1.6)) * (1 - age / 0.28);
						}
					}
				}
			}
		}
	}

	/** Every crater of one size class whose middle lies in a square: {x, z, radius, age 0 fresh .. 1 worn}. */
	public static java.util.List<double[]> cratersIn(int s, int x0, int z0, int wide) {
		double[] k = CRATERS[s];
		java.util.List<double[]> out = new java.util.ArrayList<>();
		for (int i = (int) Math.floor(x0 / k[0]); i <= (int) Math.floor((x0 + wide) / k[0]); i++) {
			for (int j = (int) Math.floor(z0 / k[0]); j <= (int) Math.floor((z0 + wide) / k[0]); j++) {
				double px = (i + rnd(i, j, 200 + s)) * k[0], pz = (j + rnd(i, j, 300 + s)) * k[0], t = rnd(i, j, 400 + s);
				if (px < x0 || pz < z0 || px >= x0 + wide || pz >= z0 + wide || rnd(i, j, 100 + s) > k[3] * (1 - 0.6 * at(px, pz).mare)) continue;
				out.add(new double[] {px, pz, k[1] + (k[2] - k[1]) * t * t, rnd(i, j, 500 + s)});
			}
		}
		return out;
	}

	// ---- the column ----

	public static Column at(double x, double z) {
		return at(x, z, 0);
	}

	/** {@code coarse}: the map's step in blocks; detail smaller than it is left out. 0 = everything. */
	public static Column at(double x, double z, double coarse) {
		Column c = new Column();
		double warp = 120 * noise(x / 700, z / 700, 3);
		double sea = 0.5 * fbm((x + warp) / 2300, (z - warp) / 2300, 4, 11) + 0.95 * noise(x / 13000, z / 13000, 12) + 0.35 * noise(x / 5200, z / 5200, 13) + 0.02;
		c.mare = MoonPath.smooth(0.02, 0.13, sea);
		double high = 1 - c.mare;
		c.height = BASE - 15 * c.mare;
		c.height += fbm(x / 520, z / 520, 3, 21) * 26 * (0.12 + 0.88 * high);
		if (coarse < 60) c.height += fbm(x / 96, z / 96, 2, 31) * 5.5 * (0.25 + 0.75 * high);
		if (coarse < 12) c.height += noise(x / 21, z / 21, 41) * 1.1 * (0.5 + 0.5 * high);
		c.tone = fbm(x / 380, z / 380, 3, 51) * 0.3;
		craters(c, x, z, coarse);

		// Rilles: long winding channels where lava once ran, mostly near and in the seas.
		double bend = 60 * noise(x / 210, z / 210, 61);
		double line = noise((x + bend) / 900, (z - bend) / 900, 71), where = noise(x / 1400, z / 1400, 81) + 0.35 * c.mare;
		double w = 0.021;
		if (where > 0.1 && Math.abs(line) < w) {
			double q = line / w;
			c.height -= 15 * MoonPath.smooth(0.1, 0.3, where) * Math.pow(1 - q * q, 0.7);
			c.tone -= 0.2 * (1 - q * q);
		}

		double far = Math.hypot(x, z);
		double pad = 1 - MoonPath.smooth(PAD_IN, PAD_OUT, far);
		if (pad > 0) {
			double flat = BASE + noise(x / 34, z / 34, 91) * 1.3 + noise(x / 11, z / 11, 92) * 0.35;
			c.height += (flat - c.height) * pad;
			c.mare *= 1 - pad;
			c.tone *= 1 - 0.6 * pad;
		}
		c.height = Math.max(-20, Math.min(220, c.height));
		if (coarse == 0) tube(c, x, z, far);
		return c;
	}

	/** Lava tubes: round tunnels that wander under the land at about y 34, with a skylight here and there. */
	private static void tube(Column c, double x, double z, double far) {
		if (far < PAD_IN + 40) return;
		double n = tubeLine(x, z);
		if (Math.abs(n) > 0.12) return;
		double e = 2, gx = (tubeLine(x + e, z) - n) / e, gz = (tubeLine(x, z + e) - n) / e;
		double slope = Math.max(0.0012, Math.hypot(gx, gz));
		double off = Math.abs(n) / slope;
		double size = 6.5 + 3 * noise(x / 60, z / 60, 111) + 1.2 * noise(x / 9, z / 9, 112);
		double here = MoonPath.smooth(-0.15, 0.0, noise(x / 800, z / 800, 113));
		size *= here;
		if (size < 2 || off > size) return;
		c.tubeY = 34 + 9 * noise(x / 240, z / 240, 114);
		c.tubeSize = Math.sqrt(size * size - off * off);
		c.skylight = off < size * 0.72 && noise(x / 58, z / 58, 115) > 0.6;
	}

	/**
	 * The lava tube nearest this place, or null where none runs: {how far to its middle line, the way there x and z, the height
	 * of its middle, half its width}. For things that live in them.
	 */
	public static double[] tubeNear(double x, double z) {
		if (Math.hypot(x, z) < PAD_IN + 40) return null;
		double n = tubeLine(x, z), e = 2, gx = (tubeLine(x + e, z) - n) / e, gz = (tubeLine(x, z + e) - n) / e;
		double slope = Math.max(0.0012, Math.hypot(gx, gz)), off = Math.abs(n) / slope;
		if (off > 40) return null;
		double size = (6.5 + 3 * noise(x / 60, z / 60, 111) + 1.2 * noise(x / 9, z / 9, 112)) * MoonPath.smooth(-0.15, 0.0, noise(x / 800, z / 800, 113));
		if (size < 2) return null;
		double s = n > 0 ? -1 : 1;
		return new double[] {off, s * gx / slope, s * gz / slope, 34 + 9 * noise(x / 240, z / 240, 114), size};
	}

	private static double tubeLine(double x, double z) {
		return noise(x / 310, z / 310, 101) + 0.22 * noise(x / 90, z / 90, 102);
	}

	/** Grey for the far globe: 0 black .. 1 white, lit from {@code (lx, lz)} along the ground. */
	public static double shade(double x, double z, double step, double lx, double lz) {
		Column c = at(x, z, step);
		double e = Math.max(1, step * 0.75);
		double ahead = at(x + lx * e, z + lz * e, step).height;
		double slope = (c.height - ahead) / e;   // the side facing the light is bright
		double grey = 0.64 - 0.3 * c.mare + 0.16 * c.tone;
		return Math.max(0.05, Math.min(1, grey * (1 + Math.max(-0.55, Math.min(0.5, slope * 1.1)))));
	}
}
