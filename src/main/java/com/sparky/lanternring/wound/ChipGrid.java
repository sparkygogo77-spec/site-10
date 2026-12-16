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

	/* ---------------- 🧱 CHIPFALL: pieces, what joins what, settling ---------------- */

	private void set(int x, int y, int z) {
		int i = idx(x, y, z);
		long m = 1L << (i & 63);
		if ((bits[i >> 6] & m) != 0) return;
		bits[i >> 6] |= m;
		solid++;
	}

	/** Just one cuboid, {x0..x1) and so on in sixteenths. */
	public static ChipGrid box(int x0, int y0, int z0, int x1, int y1, int z1) {
		ChipGrid g = new ChipGrid();
		for (int x = Math.max(0, x0); x < Math.min(N, x1); x++) for (int y = Math.max(0, y0); y < Math.min(N, y1); y++)
			for (int z = Math.max(0, z0); z < Math.min(N, z1); z++) g.set(x, y, z);
		return g;
	}

	/** An empty grid. */
	public static ChipGrid empty() {
		return new ChipGrid();
	}

	/**
	 * What is left split into its separate pieces (sixteenths joined face to face), biggest first. A block shot through at
	 * its middle all the way across comes apart into a top and a bottom.
	 */
	public List<ChipGrid> pieces() {
		List<ChipGrid> out = new ArrayList<>();
		if (solid == CELLS) {
			out.add(copy());
			return out;
		}
		long[] seen = new long[bits.length];
		int[] stack = new int[CELLS];
		for (int start = 0; start < CELLS; start++) {
			if ((bits[start >> 6] >>> (start & 63) & 1L) == 0 || (seen[start >> 6] >>> (start & 63) & 1L) != 0) continue;
			ChipGrid g = new ChipGrid();
			int top = 0;
			stack[top++] = start;
			seen[start >> 6] |= 1L << (start & 63);
			while (top > 0) {
				int i = stack[--top];
				int x = i & 15, y = i >> 4 & 15, z = i >> 8 & 15;
				g.set(x, y, z);
				for (int k = 0; k < 6; k++) {
					int nx = x + (k == 4 ? -1 : k == 5 ? 1 : 0), ny = y + (k == 0 ? -1 : k == 1 ? 1 : 0), nz = z + (k == 2 ? -1 : k == 3 ? 1 : 0);
					if (nx < 0 || ny < 0 || nz < 0 || nx >= N || ny >= N || nz >= N) continue;
					int j = idx(nx, ny, nz);
					if ((bits[j >> 6] >>> (j & 63) & 1L) == 0 || (seen[j >> 6] >>> (j & 63) & 1L) != 0) continue;
					seen[j >> 6] |= 1L << (j & 63);
					stack[top++] = j;
				}
			}
			out.add(g);
		}
		out.sort((a, b) -> b.solid - a.solid);
		return out;
	}

	/**
	 * Does this grid touch {@code other} (the block next to it across side {@code face}, a Direction ordinal: down, up, north,
	 * south, west, east) anywhere? {@code other} null is a whole block.
	 */
	public boolean joins(int face, ChipGrid other) {
		for (int a = 0; a < N; a++) for (int b = 0; b < N; b++) {
			int x, y, z, ox, oy, oz;
			switch (face) {
				case 0 -> { x = a; y = 0; z = b; ox = a; oy = N - 1; oz = b; }
				case 1 -> { x = a; y = N - 1; z = b; ox = a; oy = 0; oz = b; }
				case 2 -> { x = a; y = b; z = 0; ox = a; oy = b; oz = N - 1; }
				case 3 -> { x = a; y = b; z = N - 1; ox = a; oy = b; oz = 0; }
				case 4 -> { x = 0; y = a; z = b; ox = N - 1; oy = a; oz = b; }
				default -> { x = N - 1; y = a; z = b; ox = 0; oy = a; oz = b; }
			}
			if (at(x, y, z) && (other == null || other.at(ox, oy, oz))) return true;
		}
		return false;
	}

	/** This with {@code b}'s sixteenths taken out. */
	public ChipGrid minus(ChipGrid b) {
		ChipGrid g = new ChipGrid();
		for (int i = 0; i < bits.length; i++) {
			g.bits[i] = bits[i] & ~b.bits[i];
			g.solid += Long.bitCount(g.bits[i]);
		}
		return g;
	}

	public ChipGrid plus(ChipGrid b) {
		ChipGrid g = new ChipGrid();
		for (int i = 0; i < bits.length; i++) {
			g.bits[i] = bits[i] | b.bits[i];
			g.solid += Long.bitCount(g.bits[i]);
		}
		return g;
	}

	public boolean overlaps(ChipGrid b) {
		for (int i = 0; i < bits.length; i++) if ((bits[i] & b.bits[i]) != 0) return true;
		return false;
	}

	/** The lowest layer with anything in it, or N when empty. */
	public int bottom() {
		for (int y = 0; y < N; y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) if (at(x, y, z)) return y;
		return N;
	}

	/** The same shape moved down {@code by} sixteenths (what falls lands on its own bottom: nothing floats in its cell). */
	public ChipGrid down(int by) {
		return shift(-by);
	}

	/** The same shape moved up {@code dy} sixteenths (down when negative); what leaves the block is dropped. */
	public ChipGrid shift(int dy) {
		if (dy == 0) return copy();
		ChipGrid g = new ChipGrid();
		if (dy >= N || dy <= -N) return g;
		for (int y = Math.max(0, -dy); y < Math.min(N, N - dy); y++) for (int z = 0; z < N; z++) for (int x = 0; x < N; x++) if (at(x, y, z)) g.set(x, y + dy, z);
		return g;
	}

	/**
	 * 🧱 CHIPFALL: a falling {@code piece} settling into a column of three blocks ({@code cells}, bottom first: what is in
	 * each, a full grid for what it cannot go into). {@code at} is where its own bottom row starts, in sixteenths up from the
	 * column's floor. It is lifted clear if it overlaps, then dropped until it rests on something. Returns where it ends.
	 */
	public static int settle(ChipGrid[] cells, ChipGrid piece, int at) {
		int top = cells.length * N;
		while (at < top && hits(cells, piece, at)) at++;
		while (at > 0 && !hits(cells, piece, at - 1)) at--;
		return at;
	}

	/** Does the piece placed {@code at} sixteenths up the column overlap anything in it? */
	public static boolean hits(ChipGrid[] cells, ChipGrid piece, int at) {
		for (int k = 0; k < cells.length; k++) {
			int dy = at - k * N;
			if (dy >= N || dy <= -N) continue;
			if (cells[k].overlaps(piece.shift(dy))) return true;
		}
		return false;
	}

	/** As short text ("" for a whole block), for an entity's synced data. */
	public String text() {
		if (solid == CELLS) return "";
		java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(bits.length * 8);
		for (long l : bits) b.putLong(l);
		return java.util.Base64.getEncoder().encodeToString(b.array());
	}

	public static ChipGrid ofText(String s) {
		if (s == null || s.isEmpty()) return full();
		ChipGrid g = new ChipGrid();
		try {
			java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(java.util.Base64.getDecoder().decode(s));
			for (int i = 0; i < g.bits.length; i++) {
				g.bits[i] = b.getLong();
				g.solid += Long.bitCount(g.bits[i]);
			}
		} catch (RuntimeException e) {
			return full();
		}
		return g;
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
