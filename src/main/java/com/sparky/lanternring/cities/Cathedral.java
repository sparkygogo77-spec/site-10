package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.Plot.Pen;
import java.util.Random;

/**
 * The wizard cathedral. Rare, and never the same twice: its towers, its glass and above all its one wonder come from the
 * city's seed. Wonder 0: the spire broke off and hangs over its stump; 1: a tree of light has grown up through the roof;
 * 2: rings hang round the spire; 3: a river runs up its front and over the roof.
 */
public final class Cathedral {
	public static final int W = 27, D = 46;
	private static final String S = "deepslate_bricks", WEAR = "cracked_deepslate_bricks", SMOOTH = "polished_deepslate", LEAD = "deepslate_tile", RIB = "polished_tuff";
	private static final String GLOW = Builds.GLOW, CRYSTAL = "lanternring:hope_crystal";
	private static final int N0 = 8, N1 = 18, C = 13, Z0 = 6, Z1 = 36, WALL = 17, AISLE = 9;

	private Cathedral() {
	}

	private static String stairs(String facing, boolean upside) {
		return "deepslate_brick_stairs[facing=" + facing + ",half=" + (upside ? "top" : "bottom") + "]";
	}

	/** towers 0: one over the door; 1: a pair; 2: one tall and one never finished. */
	public static void build(Pen b, int wonder, int towers, String glass, boolean round) {
		Random r = b.rng;
		String light = "light_blue_stained_glass", stain = glass + "_stained_glass";
		b.box(0, -5, 0, W - 1, 0, D - 1, S, WEAR, "cobbled_deepslate");
		b.box(2, 1, Z0 - 1, 24, 1, Z1 + 1, S, SMOOTH);
		b.air(3, 2, Z0, 23, 32, Z1);
		// Dark tiles, with one line of light down the middle that leads to the heart.
		b.box(4, 1, Z0, 22, 1, Z1 + 6, SMOOTH, "deepslate_tiles", "polished_tuff");
		for (int z = Z0; z <= Z1 - 4; z++) b.s(C, 1, z, z % 4 == 0 ? GLOW : "polished_blackstone");
		for (int x : new int[] {3, 23}) b.box(x, 2, Z0, x, AISLE, Z1, S, WEAR);
		for (int z = Z0; z <= Z1; z++) {
			for (int i = 0; i < 5; i++) {
				String slab = LEAD + ((i & 1) == 0 ? "_slab[type=bottom]" : "_slab[type=top]");
				b.s(3 + i, AISLE + i / 2 + 1, z, slab);
				b.s(23 - i, AISLE + i / 2 + 1, z, slab);
			}
			b.s(2, AISLE, z, stairs("east", true));
			b.s(24, AISLE, z, stairs("west", true));
		}
		for (int x : new int[] {N0, N1}) b.box(x, 9, Z0, x, WALL, Z1, S, WEAR);
		for (int z = Z0; z <= Z1; z += 5) {
			for (int x : new int[] {N0, N1}) {
				int in = x == N0 ? 1 : -1, px = x == N0 ? 1 : 25;
				String toNave = in > 0 ? "east" : "west", off = in > 0 ? "west" : "east";
				b.box(x, 2, z, x, 9, z, "polished_basalt[axis=y]");
				b.s(x, 2, z, SMOOTH);
				b.box(x + in, 10, z, x + in, WALL, z, "polished_basalt[axis=y]");
				for (int i = 1; i <= 4; i++) b.s(x + in * i, WALL - 1 + i, z, RIB);
				if (z + 5 <= Z1) {
					b.s(x, 8, z + 1, stairs("north", true));
					b.s(x, 8, z + 4, stairs("south", true));
					b.box(x, 11, z + 2, x, WALL - 2, z + 3, stain);
					b.box(x, WALL - 1, z + 2, x, WALL - 1, z + 3, GLOW);
					b.box(x, 10, z + 1, x, 10, z + 4, RIB);
					b.box(x, 12, z + 1, x, WALL - 3, z + 1, light);
					b.box(x, 12, z + 4, x, WALL - 3, z + 4, light);
					int ax = x == N0 ? 3 : 23;
					b.box(ax, 4, z + 2, ax, 7, z + 3, stain);
					b.box(ax, 8, z + 2, ax, 8, z + 3, GLOW);
					b.box(ax, 3, z + 1, ax, 3, z + 4, RIB);
				}
				// A stepping pier outside, and a flyer from it over the aisle to the nave wall.
				b.box(px, -4, z, px + in, 8, z, S, WEAR);
				b.box(px, 9, z, px, 13, z, RIB, SMOOTH);
				b.s(px + in, 9, z, stairs(off.equals("west") ? "west" : "east", false));
				b.s(px, 14, z, "deepslate_brick_wall");
				b.s(px, 15, z, Builds.LAMP);
				for (int i = 1; i <= 6; i++) {
					b.s(px + in * i, 11 + (i + 1) / 2, z, "deepslate_brick_slab[type=" + ((i & 1) == 1 ? "bottom]" : "top]"));
					if (i < 3) b.s(px + in * i, 11, z, stairs(off, true));
				}
				b.soft(px + in * 5, 13, z, stairs(toNave, true));
			}
		}
		int ridge = b.roof(N0, Z0, N1, Z1, WALL + 1, true, true, LEAD, "deepslate_tiles", S, RIB);
		for (int z = Z0; z <= Z1; z += 2) b.soft(C, ridge + 1, z, "polished_blackstone_brick_wall");
		transepts(b, stain, round);
		front(b, stain, light, round);
		apse(b, stain);
		// The heart hangs over the crossing, held by nothing.
		int hz = Z1 - 2;
		for (int x = -2; x <= 2; x++) for (int y = -3; y <= 3; y++) for (int z = -2; z <= 2; z++) {
			double q = Math.abs(x) + Math.abs(z) + Math.abs(y) * 0.7;
			if (q <= 2.4) b.s(C + x, 10 + y, hz + z, q < 1 ? GLOW : CRYSTAL);
		}
		b.walls(C - 2, 1, hz - 2, C + 2, 1, hz + 2, "crying_obsidian", "polished_blackstone");
		b.spot("wizard", C, 2, hz - 4, 180);
		b.spot("work", C + 4, 2, hz, 90);
		b.bed(5, 2, Z1 - 1, "blue");
		// A place somebody works in: shelves down the aisles, benches, a still, a cauldron.
		for (int z = Z0 + 1; z < Z1 - 4; z++) {
			if (z % 5 == 1 || z % 5 == 2) {
				b.box(4, 2, z, 4, 3, z, "bookshelf", "chiseled_bookshelf[facing=east]");
				if (r.nextBoolean()) b.box(22, 2, z, 22, 3, z, "bookshelf", "chiseled_bookshelf[facing=west]");
			}
			if (z % 3 == 0 && z > Z0 + 2) for (int x : new int[] {10, 11, 15, 16}) b.s(x, 2, z, "dark_oak_stairs[facing=north,half=bottom]");
		}
		b.s(21, 2, Z1 - 2, "brewing_stand");
		b.s(21, 2, Z1 - 4, "enchanting_table");
		b.s(20, 2, Z1, "water_cauldron[level=3]");
		b.s(C + 5, 2, hz + 2, "lectern[facing=north]");
		for (int z = Z0 + 3; z < Z1; z += 5) for (int x : new int[] {6, 20}) {
			b.s(x, AISLE - 1, z, Builds.HUNG);
			b.s(x, AISLE, z, Builds.CHAIN);
		}
		if (towers == 0) {
			tower(b, 4, Z0 - 1, 36, wonder == 0, stain, false);
			b.box(22, 1, Z0 - 2, 23, 14, Z0 - 1, RIB, SMOOTH);
			b.box(22, 15, Z0 - 2, 23, 17, Z0 - 1, "deepslate_brick_wall");
		} else {
			tower(b, 4, Z0 - 1, 32, wonder == 0, stain, false);
			tower(b, 22, Z0 - 1, towers == 1 ? 32 : 17, false, stain, false);
			if (towers == 2) {
				b.air(18, 18, Z0 - 5, 26, 40, Z0 + 3);
				for (int i = 0; i < 4; i++) b.box(19 + i * 2, 18, Z0 - 4 + i, 19 + i * 2, 20 + r.nextInt(3), Z0 - 4 + i, "dark_oak_fence");
				for (int i = 0; i < 12; i++) b.soft(19 + r.nextInt(7), 18, Z0 - 4 + r.nextInt(7), S);
			}
		}
		int tx = 4, tz = Z0 - 1;
		if (wonder == 1) tree(b, C, 2, hz + 5, ridge);
		if (wonder == 2) {
			ring(b, tx, 38, tz, 9, 0.35, 0.2, "waxed_oxidized_cut_copper", false);
			ring(b, tx, 41, tz, 7, -0.5, 0.45, CRYSTAL, true);
			ring(b, tx, 45, tz, 5, 0.15, -0.6, "waxed_cut_copper", false);
		}
		if (wonder == 3) river(b, ridge);
	}

	/** Two arms as high as the nave, so from above it is a cross and from the side it has a face of its own. */
	private static void transepts(Pen b, String stain, boolean round) {
		int a = 26, e = 32;
		for (int s : new int[] {-1, 1}) {
			int in = s < 0 ? N0 : N1, out = s < 0 ? 0 : 26;
			b.box(in, -4, a, out, 1, e, S, WEAR);
			b.box(in, 2, a, out, WALL, a, S, WEAR);
			b.box(in, 2, e, out, WALL, e, S, WEAR);
			b.box(out, 2, a, out, WALL, e, S, WEAR);
			b.air(in, 2, a + 1, out - s, WALL + 6, e - 1);
			for (int i = 0; i <= 3; i++) {
				int x0 = Math.min(in, out) - (s < 0 ? 1 : 0), x1 = Math.max(in, out) + (s > 0 ? 1 : 0);
				for (int x = x0; x <= x1; x++) {
					boolean rim = x == out + s;
					for (int[] c : new int[][] {{a - 1 + i, 0}, {e + 1 - i, 1}}) {
						b.s(x, WALL + 1 + i * 2, c[0], rim ? RIB : "deepslate_tiles");
						b.s(x, WALL + 2 + i * 2, c[0], (rim ? RIB : LEAD) + "_stairs[facing=" + (c[1] == 0 ? "south" : "north") + ",half=bottom]");
					}
				}
				b.box(out, WALL + 1 + i * 2, a + i, out, WALL + 2 + i * 2, e - i, S, WEAR);
			}
			b.box(in, WALL + 8, 29, out + s, WALL + 8, 29, "deepslate_tiles");
			b.box(in, WALL + 9, 29, out + s, WALL + 9, 29, RIB + "_slab[type=bottom]");
			// Its window: three tall lights, or a small wheel.
			for (int y = 4; y <= WALL + 2; y++) for (int z = a + 1; z < e; z++) {
				int q = Math.abs(z - 29);
				boolean wheel = round && y > 10 && Math.hypot(q, y - 14) < 3.2, tall = !round && q < 3 && y < WALL + 2 - q * 2, low = round && y < 9 && q < 3;
				if (wheel || tall || low) b.s(out, y, z, wheel ? Math.hypot(q, y - 14) < 0.8 ? GLOW : stain : q == 1 ? RIB : y == 4 ? GLOW : stain);
			}
			for (int z : new int[] {a, e}) {
				b.box(out, -4, z, out, WALL + 1, z, RIB, SMOOTH);
				b.box(out, WALL + 2, z, out, WALL + 4, z, "deepslate_brick_wall");
				b.s(out, WALL + 5, z, Builds.LAMP);
			}
		}
		b.air(N0, 2, a + 1, N0, 9, e - 1);
		b.air(N1, 2, a + 1, N1, 9, e - 1);
	}

	/** A deep door that steps in three times, and a great window over it. */
	private static void front(Pen b, String stain, String light, boolean round) {
		b.box(N0, 2, Z0 - 1, N1, WALL + 1, Z0 - 1, S, WEAR);
		for (int i = 0; i <= 5; i++) b.box(N0 + i, WALL + 1 + i * 2, Z0 - 1, N1 - i, WALL + 2 + i * 2, Z0 - 1, S, WEAR);
		for (int i = 2; i >= 0; i--) {
			int hw = 2 + i, h = 7 + i;
			for (int y = 2; y <= h; y++) for (int x = C - hw; x <= C + hw; x++) {
				int half = hw - Math.max(0, y - (h - hw)), q = Math.abs(x - C);
				if (q <= half) b.s(x, y, Z0 - 1 - i, q == half ? i == 1 ? SMOOTH : RIB : i == 0 && (y > 4 || q == 1) ? y > 4 ? stain : "dark_oak_planks" : "air");
			}
		}
		b.door(C, 2, Z0 - 1, "dark_oak", "south");
		b.s(C, 4, Z0 - 1, "dark_oak_planks");
		b.box(C - 5, 1, Z0 - 4, C + 5, 1, Z0 - 2, SMOOTH);
		for (int x = C - 5; x <= C + 5; x++) b.s(x, 1, Z0 - 5, stairs("south", false));
		b.spot("cathedral", C, 2, Z0 - 4, 180);
		for (int x = -4; x <= 4; x++) for (int y = -4; y <= 4; y++) {
			double q = round ? Math.hypot(x, y) : Math.max(Math.abs(x) * 1.3, Math.abs(x) + Math.abs(y) * 0.6);
			if (q > 4.3) continue;
			boolean bar = q > 3.4 || q > 1.2 && (round ? x == 0 || y == 0 || Math.abs(x) == Math.abs(y) : x == 0 || y % 3 == 0);
			b.s(C + x, 14 + y, Z0 - 1, bar ? RIB : q < 1.3 ? "sea_lantern" : (x + y & 1) == 0 ? stain : light);
			if (!bar) b.s(C + x, 14 + y, Z0, "light[level=14]");
		}
	}

	private static void apse(Pen b, String stain) {
		for (int y = -4; y <= WALL; y++) for (int x = N0 - 1; x <= N1 + 1; x++) for (int z = 0; z <= 7; z++) {
			double q = Math.hypot(x - C, z * 0.95);
			if (q > 6) continue;
			if (q > 4.8) b.s(x, y, Z1 + 1 + z, y > 3 && y < WALL - 2 && (x + z) % 3 != 0 ? stain : b.any(S, WEAR));
			else if (y > 1) b.s(x, y, Z1 + 1 + z, "air");
		}
		for (int i = 0; i <= 6; i++) for (int x = -7; x <= 7; x++) for (int z = 0; z <= 8; z++) {
			double q = Math.hypot(x, z);
			if (q <= 6.6 - i && q > 5.2 - i) b.box(C + x, WALL + i * 2, Z1 + 1 + z, C + x, WALL + 1 + i * 2, Z1 + 1 + z, "deepslate_tiles", "cracked_deepslate_tiles");
		}
	}

	private static void tower(Pen b, int cx, int cz, int h, boolean broken, String stain, boolean porch) {
		int r = 3, from = porch ? 11 : 1;
		if (porch) {
			for (int x : new int[] {-r, r}) for (int z : new int[] {-r, r}) b.box(cx + x, -4, cz + z, cx + x, 10, cz + z, S, SMOOTH);
			for (int x : new int[] {-1, 1}) for (int z : new int[] {-r, r}) {
				b.s(cx + x * (r - 1), 10, cz + z, stairs(x > 0 ? "east" : "west", true));
				b.s(cx + z, 10, cz + x * (r - 1), stairs(x > 0 ? "south" : "north", true));
			}
			b.box(cx - r, 11, cz - r, cx + r, 11, cz + r, SMOOTH);
		}
		for (int y = from; y <= h; y++) {
			for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
				boolean ex = Math.abs(x) == r, ez = Math.abs(z) == r;
				int along = ex ? z : x;
				if (!ex && !ez) {
					if (y > from) b.s(cx + x, y, cz + z, y == h - 6 ? GLOW : "air");
					continue;
				}
				boolean belfry = y > h - 6 && y < h - 1 && !(ex && ez) && Math.abs(along) < r - 1;
				boolean slit = y > from + 3 && y < h - 8 && y % 6 < 3 && along == 0;
				b.s(cx + x, y, cz + z, belfry ? along == 0 ? "air" : "iron_bars" : slit ? y % 6 == 2 ? GLOW : stain : ex && ez ? RIB : b.any(S, WEAR, "deepslate_tiles"));
			}
			if (y % 8 == 0 || y == h) for (int i = -r - 1; i <= r + 1; i++) {
				b.soft(cx + i, y, cz - r - 1, stairs("south", true));
				b.soft(cx + i, y, cz + r + 1, stairs("north", true));
				b.soft(cx - r - 1, y, cz + i, stairs("east", true));
				b.soft(cx + r + 1, y, cz + i, stairs("west", true));
			}
		}
		for (int x : new int[] {-r, r}) for (int z : new int[] {-r, r}) {
			b.box(cx + x, h + 1, cz + z, cx + x, h + 4, cz + z, "deepslate_brick_wall");
			b.s(cx + x, h + 5, cz + z, Builds.LAMP);
		}
		if (h < 20) return;
		if (!broken) {
			spire(b, cx, h + 1, cz, r, 0, 99);
			return;
		}
		// A stump, then six blocks of nothing with stones hanging in it, then the rest, knocked a little aside.
		spire(b, cx, h + 1, cz, r, 0, 5);
		spire(b, cx + 1, h + 7, cz - 1, r, 5, 99);
		for (int i = 0; i < 18; i++) {
			double a = i * 2.4, q = 1 + i % 4 * 1.1;
			b.soft(cx + (int) Math.round(Math.cos(a) * q), h + 6 + i % 6, cz + (int) Math.round(Math.sin(a) * q), i % 4 == 0 ? CRYSTAL : i % 3 == 0 ? "deepslate_tiles" : "cobbled_deepslate_slab[type=bottom]");
		}
		b.box(cx, h + 2, cz, cx, h + 6, cz, GLOW);
	}

	/** An eight-sided spire, four up for one in; only the courses from a to z, so a spire can be broken. */
	private static void spire(Pen b, int cx, int y, int cz, int r, int from, int to) {
		int courses = (r + 1) * 4;
		for (int i = from; i < Math.min(courses, to); i++) {
			double q = (r + 0.6) * (1 - i / (double) courses);
			for (int x = -r; x <= r; x++) for (int z = -r; z <= r; z++) {
				double o = Math.max(Math.max(Math.abs(x), Math.abs(z)), (Math.abs(x) + Math.abs(z)) * 0.72);
				if (o <= q && (o > q - 1.2 || i == from && from > 0)) {
					b.s(cx + x, y + i, cz + z, i % 5 == 4 && (x == 0 || z == 0) ? GLOW : b.any("deepslate_tiles", "cracked_deepslate_tiles", "polished_deepslate"));
				}
			}
		}
		if (to >= courses) {
			b.s(cx, y + courses, cz, "polished_blackstone_brick_wall");
			b.s(cx, y + courses + 1, cz, "lightning_rod[facing=up]");
		}
	}

	private static void tree(Pen b, int cx, int y, int cz, int ridge) {
		double x = cx, z = cz;
		int crown = ridge + 10;
		for (int i = y; i < crown; i++) {
			x += Math.sin(i * 0.31) * 0.22;
			z += Math.cos(i * 0.23) * 0.16;
			double q = 2.1 - 1.1 * (i - y) / (crown - y);
			for (int a = -3; a <= 3; a++) for (int c = -3; c <= 3; c++) {
				double o = Math.hypot(a, c);
				int bx = (int) Math.round(x) + a, bz = (int) Math.round(z) + c;
				if (o <= q) b.s(bx, i, bz, o > q - 0.5 && (i + a) % 7 == 0 ? GLOW : "dark_oak_wood[axis=y]");
				else if (o <= q + 1.4 && i > ridge - 14 && i < ridge + 2) b.s(bx, i, bz, "air");
			}
		}
		for (int k = 0; k < 15; k++) {
			double a = k * 2.4, up = 0.12 + k % 3 * 0.24, px = x, py = crown - 7 + k * 0.45, pz = z;
			for (int i = 0; i < 8 + k % 5; i++) {
				px += Math.cos(a) * 0.95;
				pz += Math.sin(a) * 0.95;
				py += up;
				b.s((int) Math.round(px), (int) Math.round(py), (int) Math.round(pz), "dark_oak_wood[axis=" + (Math.abs(Math.cos(a)) > 0.7 ? "x]" : "z]"));
			}
			for (int i = -3; i <= 3; i++) for (int j = -2; j <= 2; j++) for (int c = -3; c <= 3; c++) {
				double o = i * i + j * j * 2.4 + c * c;
				if (o > 9.5 || o > 5 && b.rng.nextInt(3) == 0) continue;
				b.soft((int) Math.round(px) + i, (int) Math.round(py) + j, (int) Math.round(pz) + c, o > 6 && b.rng.nextInt(7) == 0 ? GLOW : b.rng.nextInt(4) == 0 ? CRYSTAL : "azalea_leaves[persistent=true]");
			}
		}
	}

	private static void ring(Pen b, int cx, int cy, int cz, double r, double tx, double tz, String id, boolean open) {
		int n = (int) (r * 14);
		for (int i = 0; i < n; i++) {
			if (open && i % 9 < 2) continue;
			double a = Math.PI * 2 * i / n, x = Math.cos(a) * r, z = Math.sin(a) * r;
			b.s(cx + (int) Math.round(x), cy + (int) Math.round(x * tx + z * tz), cz + (int) Math.round(z), i % (n / 4) == 0 ? GLOW : id);
		}
	}

	/** Water that has forgotten which way is down: up the front in two streams, along the ridge, off the back. */
	private static void river(Pen b, int ridge) {
		for (int s : new int[] {-1, 1}) {
			for (int y = 1; y <= 18; y++) b.s(C + s * (5 + (y % 7 < 3 ? 1 : 0)), y, Z0 - 2, y % 5 == 0 ? GLOW : CRYSTAL);
			for (int i = 0; i < 6; i++) b.box(C + s * (5 - i), 18 + i * 2, Z0 - 2, C + s * (5 - i), 20 + i * 2, Z0 - 2, CRYSTAL);
			b.box(C + s * 7, 0, Z0 - 6, C + s * 10, 0, Z0 - 3, "water");
		}
		// It wanders and parts round the ridge stones, then falls in two strands that cross.
		for (int z = Z0 - 2; z <= Z1 + 9; z++) {
			int x = C + (int) Math.round(Math.sin(z * 0.45) * 1.4);
			b.s(x, ridge + 1 + (z % 9 == 4 ? 1 : 0), z, z % 8 == 0 ? GLOW : CRYSTAL);
			if (z % 5 < 2) b.s(x + (z % 2 == 0 ? 1 : -1), ridge + 1, z, CRYSTAL);
		}
		for (int y = ridge; y > 0; y--) for (int s : new int[] {-1, 1}) b.s(C + (int) Math.round(s * Math.cos(y * 0.35) * 1.6), y, Z1 + 9, y % 9 == 0 ? GLOW : CRYSTAL);
	}
}
