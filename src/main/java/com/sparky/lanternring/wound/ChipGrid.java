package com.sparky.lanternring.wound;

import java.util.ArrayList;
import java.util.List;

/**
 * 🕳 BLOCKHOLES: what is left of one block after rounds went into it, as a 16×16×16 grid of sixteenths (set = still there).
 * Rounds cut it in cuboid steps of 1, 2 or 4 sixteenths by their size; what is left is drawn and collides as a few cuboids.
 * Plain maths, no game classes, so it can be checked on its own.
 */
public final class ChipGrid {
	public static final int N = 16, CELLS = N * N * N;
	private final long[] bits = new long[CELLS / 64];
	private int solid;

	private ChipGrid() {
	}

	/** A whole block. */
	public static ChipGrid full() {
		ChipGrid g = new ChipGrid();
		java.util.Arrays.fill(g.bits, -1L);
		g.solid = CELLS;
		return g;
	}

	public ChipGrid copy() {
		ChipGrid g = new ChipGrid();
		System.arraycopy(bits, 0, g.bits, 0, bits.length);
		g.solid = solid;
		return g;
	}

	private static int idx(int x, int y, int z) {
		return x | y << 4 | z << 8;
	}

	public boolean at(int x, int y, int z) {
		if (x < 0 || y < 0 || z < 0 || x >= N || y >= N || z >= N) return false;
		int i = idx(x, y, z);
		return (bits[i >> 6] >>> (i & 63) & 1L) != 0;
	}

	private boolean clear(int x, int y, int z) {
		int i = idx(x, y, z);
		long m = 1L << (i & 63);
		if ((bits[i >> 6] & m) == 0) return false;
		bits[i >> 6] &= ~m;
		solid--;
		return true;
	}

	/** Sixteenths still there. */
	public int count() {
		return solid;
	}

	/** Share of the block still there. */
	public double left() {
		return solid / (double) CELLS;
	}

	/** Is the point (in the block's own 0..1 space) inside what is left? */
	public boolean solidAt(double x, double y, double z) {
		return at((int) Math.floor(x * N), (int) Math.floor(y * N), (int) Math.floor(z * N));
	}

	/**
	 * Cuts away every {@code cell}-sixteenths cuboid (aligned to its own size) whose middle lies within {@code r} of the line
	 * a..b (block space 0..1; the line may run outside the block). Returns sixteenths taken.
	 */
	public int cut(double ax, double ay, double az, double bx, double by, double bz, double r, int cell) {
		cell = cell >= 4 ? 4 : cell >= 2 ? 2 : 1;
		double s = cell / (double) N, h = s / 2;
		double dx = bx - ax, dy = by - ay, dz = bz - az, len2 = dx * dx + dy * dy + dz * dz;
		// Only the cuboids near the line.
		int x0 = lo(Math.min(ax, bx) - r, cell), x1 = hi(Math.max(ax, bx) + r, cell);
		int y0 = lo(Math.min(ay, by) - r, cell), y1 = hi(Math.max(ay, by) + r, cell);
		int z0 = lo(Math.min(az, bz) - r, cell), z1 = hi(Math.max(az, bz) + r, cell);
		int taken = 0;
		for (int gx = x0; gx < x1; gx += cell) for (int gy = y0; gy < y1; gy += cell) for (int gz = z0; gz < z1; gz += cell) {
			double cx = gx / (double) N + h, cy = gy / (double) N + h, cz = gz / (double) N + h;
			double t = len2 < 1e-12 ? 0 : Math.max(0, Math.min(1, ((cx - ax) * dx + (cy - ay) * dy + (cz - az) * dz) / len2));
			double ex = ax + dx * t - cx, ey = ay + dy * t - cy, ez = az + dz * t - cz;
			if (ex * ex + ey * ey + ez * ez > r * r) continue;
			for (int x = gx; x < gx + cell; x++) for (int y = gy; y < gy + cell; y++) for (int z = gz; z < gz + cell; z++) if (clear(x, y, z)) taken++;
		}
		return taken;
	}

	private static int lo(double v, int cell) {
		int i = (int) Math.floor(v * N);
		i = Math.max(0, Math.min(N, i));
		return i - i % cell;
	}

	private static int hi(double v, int cell) {
		return Math.max(0, Math.min(N, (int) Math.ceil(v * N) + cell));
	}

	/**
	 * Walks the line from {@code (x,y,z)} along the unit {@code d} for {@code len} (block space) and says how much of it runs
	 * through what is left, and where that reaches {@code want} (-1 if it never does): {solid length, distance at want, distance
	 * where the last solid ends}.
	 */
	public double[] walk(double x, double y, double z, double dx, double dy, double dz, double len, double want) {
		final double step = 1.0 / 64;
		double through = 0, at = -1, last = 0;
		for (double t = step / 2; t < len; t += step) {
			if (!solidAt(x + dx * t, y + dy * t, z + dz * t)) continue;
			through += step;
			last = t + step / 2;
			if (at < 0 && through >= want) at = t;
		}
		return new double[] {through, at, last};
	}

	/** What is left as few cuboids, {x0, y0, z0, x1, y1, z1} in sixteenths, the greedy way (along x, then y, then z). */
	public List<int[]> boxes() {
		List<int[]> out = new ArrayList<>();
		long[] used = new long[bits.length];
		for (int z = 0; z < N; z++) for (int y = 0; y < N; y++) for (int x = 0; x < N; x++) {
			if (!free(used, x, y, z)) continue;
			int x1 = x + 1;
			while (x1 < N && free(used, x1, y, z)) x1++;
			int y1 = y + 1;
			while (y1 < N && row(used, x, x1, y1, z)) y1++;
			int z1 = z + 1;
			grow:
			while (z1 < N) {
				for (int yy = y; yy < y1; yy++) if (!row(used, x, x1, yy, z1)) break grow;
				z1++;
			}
			for (int zz = z; zz < z1; zz++) for (int yy = y; yy < y1; yy++) for (int xx = x; xx < x1; xx++) {
				int i = idx(xx, yy, zz);
				used[i >> 6] |= 1L << (i & 63);
			}
			out.add(new int[] {x, y, z, x1, y1, z1});
		}
		return out;
	}

	private boolean free(long[] used, int x, int y, int z) {
		int i = idx(x, y, z);
		return at(x, y, z) && (used[i >> 6] >>> (i & 63) & 1L) == 0;
	}

	private boolean row(long[] used, int x0, int x1, int y, int z) {
		for (int x = x0; x < x1; x++) if (!free(used, x, y, z)) return false;
		return true;
	}

	/** Saved and sent as 128 ints. */
	public int[] save() {
		int[] out = new int[bits.length * 2];
		for (int i = 0; i < bits.length; i++) {
			out[i * 2] = (int) bits[i];
			out[i * 2 + 1] = (int) (bits[i] >>> 32);
		}
		return out;
	}

	public static ChipGrid load(int[] in) {
		ChipGrid g = new ChipGrid();
		if (in == null || in.length != g.bits.length * 2) return full();
		for (int i = 0; i < g.bits.length; i++) {
			g.bits[i] = (in[i * 2] & 0xFFFFFFFFL) | (long) in[i * 2 + 1] << 32;
			g.solid += Long.bitCount(g.bits[i]);
		}
		return g;
	}
}
