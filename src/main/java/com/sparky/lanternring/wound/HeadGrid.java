package com.sparky.lanternring.wound;

/**
 * 🩸 BULLETWOUND: a head as 4 x 4 x 4 blocks, each there or gone (one bit each). A bullet takes the blocks along its line,
 * few where it goes in and many where it comes out, so a shot from the left front takes the right back of the head, a low
 * one the jaw, a grazing one the crown. Axes: x from the body's left (0) to its right (1), y up, z from the face (0) to the
 * back (1). Plain maths, used by both sides.
 */
public final class HeadGrid {
	public static final int N = 4;

	private HeadGrid() {
	}

	public static int index(int x, int y, int z) {
		return x + N * (y + N * z);
	}

	public static long bit(int x, int y, int z) {
		return 1L << index(x, y, z);
	}

	public static boolean gone(long mask, int x, int y, int z) {
		return x < 0 || y < 0 || z < 0 || x >= N || y >= N || z >= N || (mask & bit(x, y, z)) != 0;
	}

	private static int cell(double v) {
		return Math.max(0, Math.min(N - 1, (int) Math.floor(v * N)));
	}

	/** The piece a bullet goes into at this point of the head, coming along {@code d}. */
	public static BodyPart part(double x, double y, double z, double dx, double dy, double dz) {
		if (y < 0.25) return z < 0.6 ? BodyPart.JAW : BodyPart.NECK;
		if (y > 0.985 || y > 0.8 && dy < -0.75) return BodyPart.CROWN;
		if (z > 0.72) return BodyPart.HEAD_BACK;
		if (y > 0.72 && z < 0.3) return BodyPart.FOREHEAD;
		return x < 0.5 ? BodyPart.HEAD_LEFT : BodyPart.HEAD_RIGHT;
	}

	/** Where along the line (0 at {@code o}, 1 at {@code o + d}) it meets the first block still there; NaN when it goes through a hole. */
	public static double firstSolid(long gone, double ox, double oy, double oz, double dx, double dy, double dz) {
		if (gone == 0) return 0;
		for (int i = 0; i <= 64; i++) {
			double t = i / 64.0 * 0.998 + 0.001, x = ox + dx * t, y = oy + dy * t, z = oz + dz * t;
			if (!gone(gone, cell(x), cell(y), cell(z))) return t;
		}
		return Double.NaN;
	}

	/**
	 * The blocks this bullet takes: in at {@code o} (0..1 in the head's box), on to {@code o + d} where it comes out, with
	 * {@code power} (a 1911 is 1). Also everything the hole leaves hanging in the air. Returns the new mask.
	 */
	public static long carve(long gone, double ox, double oy, double oz, double dx, double dy, double dz, double power) {
		long out = gone;
		double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (len < 1e-6) return out;
		double r0 = 0.10 + 0.03 * power, r1 = 0.10 + 0.21 * power;
		for (int z = 0; z < N; z++) for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			double cx = (x + 0.5) / N - ox, cy = (y + 0.5) / N - oy, cz = (z + 0.5) / N - oz;
			double t = (cx * dx + cy * dy + cz * dz) / (len * len), s = Math.max(0, Math.min(1, t));
			double ex = cx - dx * s, ey = cy - dy * s, ez = cz - dz * s;
			double r = r0 + (r1 - r0) * s * s * Math.min(1, len);
			if (ex * ex + ey * ey + ez * ez <= r * r) out |= bit(x, y, z);
		}
		// It always takes the block it goes into and the one it comes out of.
		out |= bit(cell(ox + dx * 0.02), cell(oy + dy * 0.02), cell(oz + dz * 0.02));
		out |= bit(cell(ox + dx * 0.98), cell(oy + dy * 0.98), cell(oz + dz * 0.98));
		return loose(out);
	}

	/** Blocks no longer joined to the neck are gone too. */
	private static long loose(long gone) {
		long held = 0, all = ~0L;
		for (int x = 0; x < N; x++) for (int z = 0; z < N; z++) if (!gone(gone, x, 0, z)) held |= bit(x, 0, z);
		for (int pass = 0; pass < N * 3; pass++) {
			long next = held;
			for (int z = 0; z < N; z++) for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
				if ((held & bit(x, y, z)) == 0) continue;
				if (!gone(gone, x + 1, y, z)) next |= bit(x + 1, y, z);
				if (!gone(gone, x - 1, y, z)) next |= bit(x - 1, y, z);
				if (!gone(gone, x, y + 1, z)) next |= bit(x, y + 1, z);
				if (!gone(gone, x, y - 1, z)) next |= bit(x, y - 1, z);
				if (!gone(gone, x, y, z + 1)) next |= bit(x, y, z + 1);
				if (!gone(gone, x, y, z - 1)) next |= bit(x, y, z - 1);
			}
			if (next == held) break;
			held = next;
		}
		return all & ~held;
	}

	/** The jaw: the front half of the bottom row. */
	public static final long JAW;
	static {
		long j = 0;
		for (int x = 0; x < N; x++) for (int z = 0; z < 2; z++) j |= bit(x, 0, z);
		JAW = j;
	}

	/** How much of a named piece is gone (0..1), by the blocks whose middle belongs to it. */
	public static double goneShare(long gone, BodyPart part) {
		int have = 0, lost = 0;
		for (int z = 0; z < N; z++) for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			if (where(x, y, z) != part) continue;
			have++;
			if (gone(gone, x, y, z)) lost++;
		}
		return have == 0 ? 0 : lost / (double) have;
	}

	/** The piece a block belongs to. */
	public static BodyPart where(int x, int y, int z) {
		if (y == 0) return z < 2 ? BodyPart.JAW : BodyPart.NECK;
		if (y == 3) return z == 0 ? BodyPart.FOREHEAD : BodyPart.CROWN;
		if (z == 3) return BodyPart.HEAD_BACK;
		return x < 2 ? BodyPart.HEAD_LEFT : BodyPart.HEAD_RIGHT;
	}
}
