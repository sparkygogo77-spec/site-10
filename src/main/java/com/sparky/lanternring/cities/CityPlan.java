package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.Builds.Look;
import com.sparky.lanternring.cities.Plot.Pen;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A whole city round (0, 0), y 0 the paving of its market. Streets come first, then the great buildings, then houses fill
 * both sides of every street and face it. Three plans: 0 the crossroads, 1 the river quay, 2 the hill.
 */
public final class CityPlan {
	/** The wall's half width, and how far past it the land is eased back to what it was. */
	public static final int R = 62, EASE = 16, TOP = 78;
	public static final String[] JOBS = {"butcher", "farmer", "librarian", "mason", "fletcher", "cleric", "shepherd", "leatherworker", "cartographer", "fisherman"};

	private record Street(int x0, int z0, int x1, int z1, int half) {
	}

	public final Plot plot = new Plot();
	public final int plan;
	public final boolean cathedral;
	public final long seed;
	/** Where each gate's road leaves: {x, z, dx, dz}. */
	public final List<int[]> gates = new ArrayList<>();
	private final Random rng;
	private final Look look;
	private final List<Street> streets = new ArrayList<>();
	/** 0 free, 1 street, 2 built, 3 water, 4 square. */
	private final byte[][] use = new byte[2 * R + 1][2 * R + 1];
	private int canalA = 99, canalB = 99;
	private boolean canalAlongX;

	public CityPlan(long seed, int plan, boolean cathedral, Look look) {
		this.seed = seed;
		this.plan = plan;
		this.cathedral = cathedral;
		this.look = look;
		this.rng = new Random(seed ^ 0x6369_7479L);
		layStreets();
		ground();
		great();
		houses();
		wall();
		fittings();
		plot.join();
	}

	// ---- streets ------------------------------------------------------------------------------------------------------

	private void street(int x0, int z0, int x1, int z1, int half) {
		streets.add(new Street(Math.min(x0, x1), Math.min(z0, z1), Math.max(x0, x1), Math.max(z0, z1), half));
	}

	/** Where gate n's road leaves (0 south, 1 west, 2 east) without drawing the city: {x, z, dx, dz}. */
	public static int[] gate(long seed, int plan, int n) {
		int jog = jog(new Random(seed ^ 0x6369_7479L));
		if (n == 0) return new int[] {plan == 0 ? -jog : jog, R, 0, 1};
		if (n == 1) return new int[] {-R, plan == 0 ? jog : plan == 1 ? 9 : 2, -1, 0};
		return new int[] {R, plan == 0 ? 3 - jog : plan == 1 ? 9 : -2, 1, 0};
	}

	private static int jog(Random rng) {
		return 5 + rng.nextInt(4);
	}

	private void layStreets() {
		int jog = jog(rng);
		if (plan == 0) {
			canalA = 24;
			canalB = 29;
			street(0, 12, 0, 36, 2);
			street(-jog, 36, 0, 36, 2);
			street(-jog, 36, -jog, R, 2);
			street(-R, jog, -38, jog, 2);
			street(-38, 0, -38, jog, 2);
			street(-38, 0, -14, 0, 2);
			street(14, 3, 44, 3, 2);
			street(44, 3 - jog, 44, 3, 2);
			street(44, 3 - jog, R, 3 - jog, 2);
			street(-38, -48, -38, 44, 1);
			street(-38, 44, 44, 44, 1);
			street(44, -48, 44, 44, 1);
			street(-38, -22, -14, -22, 1);
			street(14, -22, 44, -22, 1);
			street(-20, 22, 22, 22, 1);
			gates.add(new int[] {-jog, R, 0, 1});
			gates.add(new int[] {-R, jog, -1, 0});
			gates.add(new int[] {R, 3 - jog, 1, 0});
		} else if (plan == 1) {
			canalAlongX = true;
			canalA = 12;
			canalB = 20;
			street(-R, 9, R, 9, 2);
			street(-R, 23, R, 23, 2);
			street(0, 9, 0, 40, 2);
			street(0, 40, jog, 40, 2);
			street(jog, 40, jog, R, 2);
			street(-34, -46, -34, 48, 1);
			street(34, -46, 34, 48, 1);
			street(-34, 44, 34, 44, 1);
			street(-R + 8, -18, -15, -18, 1);
			street(15, -18, R - 8, -18, 1);
			gates.add(new int[] {jog, R, 0, 1});
			gates.add(new int[] {-R, 9, -1, 0});
			gates.add(new int[] {R, 9, 1, 0});
		} else {
			street(0, 12, 0, 30, 3);
			street(0, 30, jog, 30, 2);
			street(jog, 30, jog, R, 2);
			street(-R, 2, -14, 2, 2);
			street(14, -2, R, -2, 2);
			street(-30, -46, -30, 30, 1);
			street(30, -46, 30, 30, 1);
			street(-30, 30, 30, 30, 1);
			street(-48, -34, -48, 46, 1);
			street(48, -34, 48, 46, 1);
			street(-48, 46, 48, 46, 1);
			street(-48, -20, -16, -20, 1);
			street(16, -20, 48, -20, 1);
			gates.add(new int[] {jog, R, 0, 1});
			gates.add(new int[] {-R, 2, -1, 0});
			gates.add(new int[] {R, -2, 1, 0});
		}
		for (Street s : streets) fill(s.x0 - s.half, s.z0 - s.half, s.x1 + s.half, s.z1 + s.half, 1);
		fill(-14, -15, 14, 11, 4);
		if (canalA < 99) for (int i = -R; i <= R; i++) for (int c = canalA; c <= canalB; c++) {
			int x = canalAlongX ? i : c, z = canalAlongX ? c : i;
			if (use[x + R][z + R] != 1) use[x + R][z + R] = 3;
		}
	}

	private void fill(int x0, int z0, int x1, int z1, int v) {
		for (int x = Math.max(-R, x0); x <= Math.min(R, x1); x++) for (int z = Math.max(-R, z0); z <= Math.min(R, z1); z++) use[x + R][z + R] = (byte) v;
	}

	private int use(int x, int z) {
		return Math.abs(x) > R || Math.abs(z) > R ? 2 : use[x + R][z + R];
	}

	private boolean free(int x0, int z0, int x1, int z1) {
		for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) if (use(x, z) != 0) return false;
		return true;
	}

	/** Inside the wall, whose corners are cut off so it never reads as a box. */
	public static boolean inside(int x, int z) {
		return Math.abs(x) <= R && Math.abs(z) <= R && Math.abs(x) + Math.abs(z) <= R + 40;
	}

	/** Paving worn down the middle, setts at the edge, grass where nobody walks. */
	private void ground() {
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			if (!inside(x, z)) continue;
			int u = use(x, z);
			boolean edge = u == 1 && (use(x + 1, z) == 0 || use(x - 1, z) == 0 || use(x, z + 1) == 0 || use(x, z - 1) == 0);
			int r = rng.nextInt(100);
			for (int y = -5; y < 0; y++) plot.set(x, y, z, y == -1 && u == 0 ? "dirt" : "stone");
			String top = switch (u) {
				case 1 -> edge ? r < 70 ? "stone_bricks" : "mossy_stone_bricks" : r < 45 ? "cobblestone" : r < 70 ? "gravel" : r < 88 ? "stone_bricks" : "packed_mud";
				case 4 -> {
					boolean line = Math.floorMod(x, 7) == 0 || Math.floorMod(z, 7) == 0;
					yield line ? "stone_bricks" : r < 55 ? "cobblestone" : r < 78 ? "polished_andesite" : r < 92 ? "cracked_stone_bricks" : "mossy_stone_bricks";
				}
				default -> r < 8 ? "coarse_dirt" : "grass_block";
			};
			plot.set(x, 0, z, top);
			for (int y = 1; y <= 4; y++) plot.set(x, y, z, "air");
			if (u == 0 && r > 82) plot.set(x, 1, z, r > 97 ? "fern" : "short_grass");
			if (u == 3) {
				for (int y = -3; y <= 0; y++) plot.set(x, y, z, y == 0 ? "air" : "water");
				plot.set(x, -4, z, r < 60 ? "gravel" : "clay");
			}
		}
		if (canalA == 99) return;
		// The canal's stone lip, and where a street crosses it an arch you can row under.
		for (int i = -R; i <= R; i++) for (int c : new int[] {canalA - 1, canalB + 1}) {
			int x = canalAlongX ? i : c, z = canalAlongX ? c : i;
			for (int y = -4; y <= 0; y++) plot.set(x, y, z, rng.nextInt(4) == 0 ? "mossy_stone_bricks" : "stone_bricks");
			if (use(x, z) == 0) use[x + R][z + R] = 1;
		}
		for (int i = -R + 1; i < R; i++) for (int c = canalA; c <= canalB; c++) {
			int x = canalAlongX ? i : c, z = canalAlongX ? c : i;
			if (use(x, z) != 1) continue;
			for (int y = -3; y < 0; y++) plot.set(x, y, z, y == -1 && (c == canalA || c == canalB) ? "stone_bricks" : y == -1 ? "air" : "water");
			boolean rail = use(canalAlongX ? x - 1 : x, canalAlongX ? z : z - 1) == 3 || use(canalAlongX ? x + 1 : x, canalAlongX ? z : z + 1) == 3;
			if (rail) plot.set(x, 1, z, "stone_brick_wall");
			if (rail && (c == canalA || c == canalB)) plot.set(x, 2, z, Builds.LAMP);
		}
	}

	// ---- the great buildings ------------------------------------------------------------------------------------------

	private Pen pen(int x, int y, int z, int turn) {
		return new Pen(plot, new Random(rng.nextLong()), x, y, z, turn);
	}

	private void great() {
		// The market: a hall on the west side, a well, and stalls in two bent rows with a way through between them.
		int goods = rng.nextInt(Builds.GOODS.length);
		Builds.hall(pen(-4, 0, -14, 1), look);
		Builds.well(pen(1 + rng.nextInt(2), 0, -3, 0), look);
		// The hall is where the carts unload: sacks, casks and crates in heaps down its middle, with a way round them.
		String[] heap = {"barrel[facing=up]", "barrel[facing=east]", "hay_block[axis=x]", "decorated_pot[facing=north]", "composter[level=8]", look.wood() + "_planks", "dried_kelp_block", "pumpkin", "melon"};
		for (int z = -12; z <= 2; z += 4) {
			String what = heap[rng.nextInt(heap.length)];
			for (int x = -9; x <= -7; x++) for (int dz = 0; dz < 2; dz++) {
				if (rng.nextInt(5) == 0) continue;
				plot.set(x, 1, z + dz, rng.nextInt(3) == 0 ? heap[rng.nextInt(heap.length)] : what);
				if (rng.nextInt(5) < 2) plot.set(x, 2, z + dz, rng.nextBoolean() ? what : look.cloth() + "_carpet");
			}
		}
		int[][] at = {{13, -14, 1}, {13, -7, 1}, {13, 0, 1}, {4, 8, 0}, {-4, 7, 0}, {-12, 8, 0}};
		for (int i = 0; i < at.length; i++) {
			String[] g = Builds.GOODS[(goods + i) % Builds.GOODS.length];
			int turn = at[i][2];
			// Rows at the north edge face south, at the east edge west, at the south edge north.
			if (turn == 2) Builds.stall(pen(at[i][0] + 4, 0, at[i][1] + 3, 2), look, (i + plan) % 3, g[0], g[1]);
			else if (turn == 1) Builds.stall(pen(at[i][0] - 3, 0, at[i][1] + 4, 3), look, (i + plan) % 3, g[0], g[1]);
			else Builds.stall(pen(at[i][0], 0, at[i][1], 0), look, (i + plan) % 3, g[0], g[1]);
		}
		int lift = plan == 2 ? 7 : 0;
		if (cathedral) {
			// It stands north of the market and faces it.
			int z0 = -14;
			fill(-15, z0 - Cathedral.D, 15, z0 - 1, 2);
			if (lift > 0) hill(z0, lift);
			String[] glass = {"blue", "cyan", "purple", "light_blue"};
			Cathedral.build(pen(13, lift, z0 - (lift > 0 ? 3 : 0), 2), rng.nextInt(4), rng.nextInt(3), glass[rng.nextInt(4)], rng.nextBoolean());
		} else {
			green(lift);
		}
		// Three smiths, on three different streets.
		int kind = rng.nextInt(3);
		int[][] sites = plan == 0 ? new int[][] {{-35, 5, 0}, {-35, 25, 0}, {31, 8, 0}} : plan == 1 ? new int[][] {{-31, 27, 0}, {12, 27, 0}, {38, 27, 0}} : new int[][] {{-27, 6, 0}, {13, 8, 0}, {-46, 8, 0}};
		for (int i = 0; i < 3; i++) {
			int k = (kind + i) % 3, w = Smithies.size(k)[0], d = Smithies.size(k)[1];
			int[] p = sites[i];
			for (int dx = 0; dx < 24; dx++) {
				int x = p[0] + (dx % 2 == 0 ? dx / 2 : -dx / 2), z = p[1];
				if (!free(x - 1, z - 1, x + w + 1, z + d + 1)) continue;
				fill(x - 1, z - 1, x + w + 1, z + d + 1, 2);
				Smithies.build(pen(x, 0, z, 0), look, k);
				break;
			}
		}
	}

	/** A hill in three terraces under the cathedral, with broad steps up from the market. */
	private void hill(int z0, int lift) {
		for (int z = z0 - Cathedral.D - 4; z <= z0 + 1; z++) for (int x = -17; x <= 17; x++) {
			if (!inside(x, z)) continue;
			int h = Math.min(lift, Math.max(0, Math.min(17 - Math.abs(x), z0 + 1 - z) * 3));
			h = Math.abs(x) <= 6 ? Math.min(lift, Math.max(0, z0 + 2 - z)) : h;
			for (int y = 0; y <= h; y++) plot.set(x, y, z, y == h ? h == lift ? "stone_bricks" : "grass_block" : y > h - 3 ? "cobblestone" : "stone");
			if (Math.abs(x) <= 6 && h < lift) plot.set(x, h, z, Math.abs(x) == 6 ? "deepslate_bricks" : "deepslate_brick_stairs[facing=north,half=bottom]");
			for (int y = h + 1; y <= lift + 4; y++) plot.set(x, y, z, "air");
			if (Math.abs(x) == 6) plot.set(x, h + 1, z, "deepslate_brick_wall");
		}
	}

	/** A city without a cathedral has a green there instead: one old tree, a pond, benches. */
	private void green(int lift) {
		fill(-15, -R, 15, -17, 2);
		for (int x = -13; x <= 13; x++) for (int z = -46; z <= -19; z++) {
			double q = Math.hypot((x + 5) / 6.0, (z + 38) / 4.0);
			if (q < 1) {
				plot.set(x, 0, z, "water");
				plot.set(x, -1, z, "water");
				if (rng.nextInt(9) == 0) plot.set(x, 1, z, "lily_pad");
			} else if (Math.abs(x - 2 - (z + 30) / 6) < 2) plot.set(x, 0, z, "gravel");
		}
		double px = 4, pz = -34;
		for (int y = 1; y < 13; y++) {
			px += Math.sin(y * 0.5) * 0.3;
			for (int a = -2; a <= 2; a++) for (int c = -2; c <= 2; c++) if (Math.hypot(a, c) < 2.3 - y * 0.1) plot.set((int) Math.round(px) + a, y, (int) pz + c, look.log() + "[axis=y]");
		}
		for (int k = 0; k < 7; k++) {
			int cx = (int) Math.round(px + Math.cos(k * 0.9) * 5), cz = (int) Math.round(pz + Math.sin(k * 0.9) * 5), cy = 12 + k % 3 * 2;
			for (int a = -4; a <= 4; a++) for (int b = -2; b <= 3; b++) for (int c = -4; c <= 4; c++) {
				if (a * a + b * b * 2.2 + c * c < 15 + rng.nextInt(4) && plot.at(cx + a, cy + b, cz + c) == null) plot.set(cx + a, cy + b, cz + c, look.wood() + "_leaves[persistent=true]");
			}
			plot.set(cx, cy - 3, cz, Builds.HUNG);
		}
		for (int x : new int[] {-9, 10}) for (int z : new int[] {-28, -24}) {
			plot.set(x, 1, z, look.wood() + "_stairs[facing=" + (x < 0 ? "west" : "east") + ",half=bottom]");
			plot.set(x, 1, z + 1, look.wood() + "_stairs[facing=" + (x < 0 ? "west" : "east") + ",half=bottom]");
		}
	}

	// ---- houses -------------------------------------------------------------------------------------------------------

	private void houses() {
		int job = rng.nextInt(JOBS.length), last = -1;
		for (Street s : streets) {
			boolean alongX = s.z0 == s.z1;
			int from = alongX ? s.x0 : s.z0, to = alongX ? s.x1 : s.z1;
			for (int side : new int[] {-1, 1}) for (int i = from - 6; i <= to + 2; i++) {
				int w = 7 + rng.nextInt(3), d = 8 + rng.nextInt(2);
				// Storeys step out two blocks over the street, so a front stands two back from it.
				int face = (alongX ? s.z0 : s.x0) + side * (s.half + 3), back = face + side * (d - 1);
				int x0 = alongX ? i - 1 : Math.min(face, back), x1 = alongX ? i + w + 1 : Math.max(face, back), z0 = alongX ? Math.min(face, back) : i - 1, z1 = alongX ? Math.max(face, back) : i + w + 1;
				if (!free(x0, z0, x1, z1) || !inside(x0 - 3, z0 - 3) || !inside(x1 + 3, z1 + 3) || !inside(x0 - 3, z1 + 3) || !inside(x1 + 3, z0 - 3)) continue;
				int form = rng.nextInt(4);
				if (form == last) form = (form + 1) % 4;
				last = form;
				// Which corner local (0, 0) lands on, for a front that looks at the street.
				int turn = alongX ? side > 0 ? 0 : 2 : side > 0 ? 3 : 1;
				int ox = turn == 0 ? i : turn == 2 ? i + w - 1 : face, oz = turn == 3 ? i + w - 1 : turn == 1 ? i : face;
				boolean shop = s.half > 1 && rng.nextInt(5) < 3;
				Builds.house(pen(ox, 0, oz, turn), look.roofed(rng.nextInt(12)), w, d, form, shop ? JOBS[job++ % JOBS.length] : "");
				fill(x0, z0, x1, z1, 2);
				// A doorstep path across the verge.
				for (int a = 0; a < 2; a++) for (int c = 0; c < w; c++) {
					int x = alongX ? i + c : face - side * (a + 1), z = alongX ? face - side * (a + 1) : i + c;
					if (use(x, z) == 0) {
						plot.set(x, 0, z, rng.nextInt(3) == 0 ? "gravel" : "cobblestone");
						if ("minecraft:short_grass".equals(plot.at(x, 1, z)) || "minecraft:fern".equals(plot.at(x, 1, z))) plot.set(x, 1, z, "air");
					}
				}
				i += w + rng.nextInt(2);
			}
		}
	}

	// ---- the wall, lamps, gardens -------------------------------------------------------------------------------------

	private void wall() {
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			if (!inside(x, z) || inside(x - 1, z) && inside(x + 1, z) && inside(x, z - 1) && inside(x, z + 1)) continue;
			if (use(x, z) == 3) {
				for (int y = 0; y <= 5; y++) plot.set(x, y, z, y < 2 ? "iron_bars" : y == 5 ? "deepslate_brick_slab[type=bottom]" : "deepslate_bricks");
				continue;
			}
			for (int y = -5; y <= 5; y++) plot.set(x, y, z, rng.nextInt(5) == 0 ? "cracked_deepslate_bricks" : y == 4 ? "polished_tuff" : "deepslate_bricks");
			plot.set(x, 6, z, Math.floorMod(x + z, 3) == 0 ? "deepslate_brick_wall" : "deepslate_brick_slab[type=bottom]");
			// A buttress every nine blocks on the inside, so the wall has a shape.
			if (Math.floorMod(x * 2 + z * 3, 9) == 0) for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int a = x + s[0], c = z + s[1];
				if (inside(a, c) && inside(a + s[0], c + s[1]) && use(a, c) == 0) for (int y = 1; y <= 3; y++) plot.set(a, y, c, "deepslate_bricks");
			}
		}
		for (int[] g : gates) gate(g);
	}

	/** Two square towers with a room over the way through, wide enough for a carriage. */
	private void gate(int[] g) {
		boolean ns = g[2] == 0;
		for (int a = -7; a <= 7; a++) for (int c = -4; c <= 1; c++) {
			int x = g[0] + (ns ? a : c * g[2]), z = g[1] + (ns ? c * g[3] : a);
			int q = Math.abs(a);
			boolean side = q >= 3, rim = q == 7 || q == 3 || c == -4 || c == 1;
			int h = side ? 13 : 8;
			for (int y = side ? -5 : 1; y <= h; y++) {
				String s = side ? rim ? q != 5 || y % 6 != 4 ? q == 7 && (c == -4 || c == 1) ? "polished_tuff" : "deepslate_bricks" : "light_blue_stained_glass" : y == 9 ? Builds.GLOW : y < 1 ? "deepslate_bricks" : "air"
						: y < 5 ? "air" : y == 5 ? "deepslate_tiles" : c == -4 || c == 1 ? y == 7 ? "glass_pane" : "tuff_bricks" : "air";
				plot.set(x, y, z, s);
			}
			if (!side) {
				plot.set(x, 0, z, "stone_bricks");
				plot.set(x, 9, z, "deepslate_tiles");
				plot.set(x, 10, z, c == -4 || c == 1 ? "deepslate_tile_wall" : "air");
				if (c == 1 && q == 2) plot.set(x, 4, z, "deepslate_tile_stairs[facing=" + (ns ? a < 0 ? "west" : "east" : a < 0 ? "north" : "south") + ",half=top]");
				if (q == 0 && c == -1) plot.set(x, 4, z, Builds.HUNG);
			}
		}
		for (int s : new int[] {-5, 5}) {
			int x = g[0] + (ns ? s : -g[2] - (g[2] > 0 ? 1 : 0) + (g[2] > 0 ? 0 : 0)), z = g[1] + (ns ? -g[3] - (g[3] > 0 ? 1 : 0) : s);
			Builds.spike(new Pen(plot, rng, 0, 0, 0, 0), look, x, 14, z, 3);
		}
		plot.spots.add(new Plot.Spot("gate", g[0] - g[2] * 9, 1, g[1] - g[3] * 9, 0, -1));
	}

	private void fittings() {
		// Lamp posts down the streets, each where a verge meets the paving.
		int n = 0;
		for (Street s : streets) {
			boolean alongX = s.z0 == s.z1;
			for (int i = (alongX ? s.x0 : s.z0) + 4; i < (alongX ? s.x1 : s.z1) - 1; i += 11) {
				int off = (n++ & 1) == 0 ? s.half + 1 : -s.half - 1, x = alongX ? i : s.x0 + off, z = alongX ? s.z0 + off : i;
				if (Math.abs(x) >= R - 5 || Math.abs(z) >= R - 5 || use(x, z) != 0) continue;
				plot.set(x, 1, z, "polished_deepslate_wall");
				for (int y = 2; y <= 4; y++) plot.set(x, y, z, look.wood() + "_fence");
				plot.set(x, 5, z, "blue_stained_glass");
				plot.set(x, 6, z, "deepslate_tile_slab[type=bottom]");
				plot.spots.add(new Plot.Spot("lamp", x, 5, z, 0, -1));
				use[x + R][z + R] = 2;
			}
		}
		// Washing over the back lanes, goods against the walls of the shopping streets.
		for (Street s : streets) {
			boolean alongX = s.z0 == s.z1;
			for (int i = (alongX ? s.x0 : s.z0) + 2; i < (alongX ? s.x1 : s.z1) - 2; i += 3) {
				int side = rng.nextBoolean() ? 1 : -1, off = side * (s.half + 1), x = alongX ? i : s.x0 + off, z = alongX ? s.z0 + off : i;
				if (rng.nextInt(3) > 0 || use(x, z) != 0) continue;
				String[] heap = {"barrel[facing=up]", "composter[level=3]", look.log() + "[axis=" + (alongX ? "x]" : "z]"), "hay_block[axis=y]", "decorated_pot[facing=north]", "cauldron", look.wood() + "_stairs[facing=" + (alongX ? side > 0 ? "south" : "north" : side > 0 ? "east" : "west") + ",half=bottom]"};
				plot.set(x, 1, z, heap[rng.nextInt(heap.length)]);
				use[x + R][z + R] = 2;
			}
		}
		// What is left over is used: kitchen gardens, trees, wood stacks.
		for (int t = 0; t < 900; t++) {
			int x = rng.nextInt(2 * R - 8) - R + 4, z = rng.nextInt(2 * R - 8) - R + 4, k = rng.nextInt(10);
			if (!inside(x - 7, z - 7) || !inside(x + 7, z + 7) || !inside(x - 7, z + 7) || !inside(x + 7, z - 7)) continue;
			if (k < 4 && free(x - 1, z - 1, x + 7, z + 5)) {
				fill(x, z, x + 6, z + 4, 2);
				for (int a = 0; a <= 6; a++) for (int c = 0; c <= 4; c++) {
					boolean rim = a == 0 || c == 0 || a == 6 || c == 4;
					plot.set(x + a, 0, z + c, rim ? "coarse_dirt" : c == 2 ? "water" : "farmland[moisture=7]");
					plot.set(x + a, 1, z + c, rim ? a == 3 && c == 0 ? look.wood() + "_fence_gate[facing=north]" : look.wood() + "_fence" : c == 2 ? "air" : (k & 1) == 0 ? "wheat[age=7]" : "carrots[age=7]");
				}
				plot.spots.add(new Plot.Spot("garden", x + 3, 1, z - 1, 0, -1));
			} else if (k >= 7 && free(x - 3, z - 3, x + 3, z + 3)) {
				fill(x - 1, z - 1, x + 1, z + 1, 2);
				int h = 5 + rng.nextInt(3);
				for (int y = 1; y <= h; y++) plot.set(x, y, z, look.log() + "[axis=y]");
				for (int a = -3; a <= 3; a++) for (int b = -2; b <= 3; b++) for (int c = -3; c <= 3; c++) {
					if (a * a + b * b * 1.8 + c * c < 8 + rng.nextInt(4) && plot.at(x + a, h + b, z + c) == null) plot.set(x + a, h + b, z + c, look.wood().equals("spruce") ? "spruce_leaves[persistent=true]" : look.wood() + "_leaves[persistent=true]");
				}
			}
		}
	}
}
