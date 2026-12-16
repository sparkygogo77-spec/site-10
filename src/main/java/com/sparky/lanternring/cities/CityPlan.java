package com.sparky.lanternring.cities;

import com.sparky.lanternring.cities.Builds.Look;
import com.sparky.lanternring.cities.Plot.Pen;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * A whole city round (0, 0), y 0 the paving of its market. Streets come first, then the great buildings, then houses fill
 * both sides of every street and face it. Three plans: 0 the crossroads, 1 the river quay, 2 the hill.
 *
 * <p>CITIES2: the city keeps the land it stands on. The market, the cathedral and the canal sit level; everything else rises
 * and falls with the ground (one block in one at most, so every street can be walked), houses dig into the slope or stand on
 * plinths, and covered bridges join upper floors across the lanes, so a city has a second street in the air. Its rank (0 to 3)
 * says how rich and how well kept it is: a timber stockade and no bridges at 0; a stone wall with a walk round the top at 1;
 * towers, battlements and covered bridges at 2; at 3 a tall wall, eight towers and a bridge over every lane that can take one.
 */
public final class CityPlan {
	/** The wall's half width, and how far past it the land is eased back to what it was. */
	public static final int R = 62, EASE = 16, TOP = 78;
	public static final String[] JOBS = {"butcher", "farmer", "librarian", "mason", "fletcher", "cleric", "shepherd", "leatherworker", "cartographer", "fisherman"};
	/** The land's heights are given on a 17 by 17 grid, a point every 8 blocks from -64 to 64. */
	public static final int GRID = 17, STEP = 8;

	private record Street(int x0, int z0, int x1, int z1, int half) {
	}

	/** A house as the bridges need it: which street and side, where along it, how wide, its floor and its pen's number. */
	private record Home(int street, int side, int at, int w, int form, int floor, int id) {
	}

	public final Plot plot = new Plot();
	public final int plan, rank;
	public final boolean cathedral;
	public final long seed;
	/** Where each gate's road leaves: {x, z, dx, dz}. */
	public final List<int[]> gates = new ArrayList<>();
	/** How many covered bridges and towers were built, for tests and the handover. */
	public int bridges, towers;
	private final Random rng;
	private final Look look;
	private final List<Street> streets = new ArrayList<>();
	private final List<Home> homes = new ArrayList<>();
	private final List<int[]> towerAt = new ArrayList<>();
	private final int[] lift;
	private final int[] gateLevel = new int[3];
	/** 0 free, 1 street, 2 built, 3 water, 4 square. */
	private final byte[][] use = new byte[2 * R + 1][2 * R + 1];
	/** The ground's height in every column, from the land, against the market's paving. */
	private final int[][] lv = new int[2 * R + 1][2 * R + 1];
	private int canalA = 99, canalB = 99;
	private boolean canalAlongX;

	public CityPlan(long seed, int plan, boolean cathedral, Look look) {
		this(seed, plan, cathedral, look, 1, null);
	}

	/** lift: the land's height on the {@link #GRID} grid against y, or null for level ground. */
	public CityPlan(long seed, int plan, boolean cathedral, Look look, int rank, int[] lift) {
		this.seed = seed;
		this.plan = plan;
		this.cathedral = cathedral;
		this.look = look;
		this.rank = Math.max(0, Math.min(3, rank));
		this.lift = lift != null && lift.length == GRID * GRID ? lift : null;
		this.rng = new Random(seed ^ 0x6369_7479L);
		layStreets();
		levels();
		reserveTowers();
		ground();
		great();
		houses();
		wall();
		towers();
		bridges();
		fittings();
		plot.join();
	}

	// ---- the lie of the land ------------------------------------------------------------------------------------------

	/** The ground's height at (x, z) against the market's paving; outside the wall, that of the nearest place inside. */
	public int level(int x, int z) {
		return lv[Math.max(-R, Math.min(R, x)) + R][Math.max(-R, Math.min(R, z)) + R];
	}

	/** Puts a block at a height counted from the ground in that column. */
	private void lay(int x, int y, int z, String id) {
		plot.set(x, y + level(x, z), z, id);
	}

	private double raw(int x, int z) {
		double gx = (x + 64) / (double) STEP, gz = (z + 64) / (double) STEP;
		int i = Math.max(0, Math.min(GRID - 2, (int) Math.floor(gx))), j = Math.max(0, Math.min(GRID - 2, (int) Math.floor(gz)));
		double fx = Math.max(0, Math.min(1, gx - i)), fz = Math.max(0, Math.min(1, gz - j));
		double a = lift[i * GRID + j], b = lift[(i + 1) * GRID + j], c = lift[i * GRID + j + 1], d = lift[(i + 1) * GRID + j + 1];
		return Math.max(-10, Math.min(18, (a * (1 - fx) + b * fx) * (1 - fz) + (c * (1 - fx) + d * fx) * fz));
	}

	private static double box(int x, int z, int x0, int z0, int x1, int z1) {
		return Math.hypot(Math.max(0, Math.max(x0 - x, x - x1)), Math.max(0, Math.max(z0 - z, z - z1)));
	}

	private static double smooth(double t) {
		t = Math.max(0, Math.min(1, t));
		return t * t * (3 - 2 * t);
	}

	/**
	 * The land under the city: the market, the cathedral or green behind it, and the canal sit level at 0; from them the
	 * ground eases out over 16 blocks to the land's own heights. Each gate's mouth sits on its own land. No column is more
	 * than one block above its neighbour, so a street is a slope you can walk and never a cliff.
	 */
	private void levels() {
		if (lift == null) return;
		double[][] v = new double[2 * R + 1][2 * R + 1];
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			double d = box(x, z, -17, -R, 17, 12);
			if (canalA < 99) d = Math.min(d, canalAlongX ? box(x, z, -R, canalA - 1, R, canalB + 1) : box(x, z, canalA - 1, -R, canalB + 1, R));
			v[x + R][z + R] = raw(x, z) * smooth(d / 16.0);
		}
		for (int n = 0; n < gates.size() && n < 3; n++) {
			int[] g = gates.get(n);
			double gl = Math.round(v[Math.max(-R, Math.min(R, g[0])) + R][Math.max(-R, Math.min(R, g[1])) + R]);
			gateLevel[n] = (int) gl;
			for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
				double w = smooth((Math.hypot(x - g[0], z - g[1]) - 9) / 12.0);
				v[x + R][z + R] = gl + (v[x + R][z + R] - gl) * w;
			}
		}
		for (int x = 0; x <= 2 * R; x++) for (int z = 0; z <= 2 * R; z++) lv[x][z] = (int) Math.round(v[x][z]);
		// Hills are cut down to slopes of one in one: forward, then back.
		for (int x = 0; x <= 2 * R; x++) for (int z = 0; z <= 2 * R; z++) {
			if (x > 0) lv[x][z] = Math.min(lv[x][z], lv[x - 1][z] + 1);
			if (z > 0) lv[x][z] = Math.min(lv[x][z], lv[x][z - 1] + 1);
		}
		for (int x = 2 * R; x >= 0; x--) for (int z = 2 * R; z >= 0; z--) {
			if (x < 2 * R) lv[x][z] = Math.min(lv[x][z], lv[x + 1][z] + 1);
			if (z < 2 * R) lv[x][z] = Math.min(lv[x][z], lv[x][z + 1] + 1);
		}
		for (int n = 0; n < gates.size() && n < 3; n++) gateLevel[n] = level(gates.get(n)[0], gates.get(n)[1]);
	}

	/** Raises (or digs) the ground under a building to its floor, so it stands on a plinth on the low side and sits in the slope on the high side. */
	private void foundation(int x0, int z0, int x1, int z1, int floor) {
		for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++) for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) {
			int g = level(x, z);
			for (int y = g - 3; y < floor; y++) plot.set(x, y, z, y > floor - 3 ? look.plinth() : rng.nextInt(4) == 0 ? "cobbled_deepslate" : "stone");
			for (int y = floor + 1; y <= g + 4; y++) plot.set(x, y, z, "air");
		}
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

	/** Paving worn down the middle, setts at the edge, grass where nobody walks; where a street climbs, a step of stairs. */
	private void ground() {
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			if (!inside(x, z)) continue;
			int u = use(x, z), here = level(x, z);
			boolean edge = u == 1 && (use(x + 1, z) == 0 || use(x - 1, z) == 0 || use(x, z + 1) == 0 || use(x, z - 1) == 0);
			int r = rng.nextInt(100);
			for (int y = -5; y < 0; y++) lay(x, y, z, y == -1 && u == 0 ? "dirt" : "stone");
			String top = switch (u) {
				case 1 -> edge ? r < 70 ? "stone_bricks" : "mossy_stone_bricks" : r < 45 ? "cobblestone" : r < 70 ? "gravel" : r < 88 ? "stone_bricks" : "packed_mud";
				case 4 -> {
					boolean line = Math.floorMod(x, 7) == 0 || Math.floorMod(z, 7) == 0;
					yield line ? "stone_bricks" : r < 55 ? "cobblestone" : r < 78 ? "polished_andesite" : r < 92 ? "cracked_stone_bricks" : "mossy_stone_bricks";
				}
				default -> r < 8 ? "coarse_dirt" : "grass_block";
			};
			// A street that climbs gets a stair where it steps up, facing the way up.
			if (u == 1 && !edge) {
				String up = null;
				if (level(x + 1, z) > here && use(x + 1, z) == 1) up = "east";
				else if (level(x - 1, z) > here && use(x - 1, z) == 1) up = "west";
				else if (level(x, z + 1) > here && use(x, z + 1) == 1) up = "south";
				else if (level(x, z - 1) > here && use(x, z - 1) == 1) up = "north";
				if (up != null && r < 80) {
					lay(x, 0, z, "cobblestone");
					lay(x, 1, z, "stone_brick_stairs[facing=" + up + ",half=bottom]");
					for (int y = 2; y <= 5; y++) lay(x, y, z, "air");
					continue;
				}
			}
			lay(x, 0, z, top);
			for (int y = 1; y <= 5; y++) lay(x, y, z, "air");
			if (u == 0 && r > 82) lay(x, 1, z, r > 97 ? "fern" : "short_grass");
			if (u == 3) {
				for (int y = -3; y <= 0; y++) lay(x, y, z, y == 0 ? "air" : "water");
				lay(x, -4, z, r < 60 ? "gravel" : "clay");
			}
		}
		if (canalA == 99) return;
		// The canal's stone lip, and where a street crosses it an arch you can row under.
		for (int i = -R; i <= R; i++) for (int c : new int[] {canalA - 1, canalB + 1}) {
			int x = canalAlongX ? i : c, z = canalAlongX ? c : i;
			for (int y = -4; y <= 0; y++) lay(x, y, z, rng.nextInt(4) == 0 ? "mossy_stone_bricks" : "stone_bricks");
			if (use(x, z) == 0) use[x + R][z + R] = 1;
		}
		for (int i = -R + 1; i < R; i++) for (int c = canalA; c <= canalB; c++) {
			int x = canalAlongX ? i : c, z = canalAlongX ? c : i;
			if (use(x, z) != 1) continue;
			for (int y = -3; y < 0; y++) lay(x, y, z, y == -1 && (c == canalA || c == canalB) ? "stone_bricks" : y == -1 ? "air" : "water");
			boolean rail = use(canalAlongX ? x - 1 : x, canalAlongX ? z : z - 1) == 3 || use(canalAlongX ? x + 1 : x, canalAlongX ? z : z + 1) == 3;
			if (rail) lay(x, 1, z, "stone_brick_wall");
			if (rail && (c == canalA || c == canalB)) lay(x, 2, z, Builds.LAMP);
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
				int floor = level(x + w / 2, z - 1);
				foundation(x, z, x + w - 1, z + d - 1, floor);
				Smithies.build(pen(x, floor, z, 0), look, k);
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
		for (int si = 0; si < streets.size(); si++) {
			Street s = streets.get(si);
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
				// Its floor is the ground at its door; uphill it digs in, downhill it stands on a plinth.
				int floor = alongX ? level(i + w / 2, face - side) : level(face - side, i + w / 2);
				foundation(alongX ? i : face, alongX ? face : i, alongX ? i + w - 1 : back, alongX ? back : i + w - 1, floor);
				Pen hp = pen(ox, floor, oz, turn);
				Builds.house(hp, look.roofed(rng.nextInt(12)), w, d, form, shop ? JOBS[job++ % JOBS.length] : "");
				homes.add(new Home(si, side, i, w, form, floor, hp.house));
				fill(x0, z0, x1, z1, 2);
				// A doorstep path across the verge, stepping down to the street where the house stands high.
				for (int a = 0; a < 2; a++) for (int c = 0; c < w; c++) {
					int x = alongX ? i + c : face - side * (a + 1), z = alongX ? face - side * (a + 1) : i + c;
					if (use(x, z) == 0) {
						int g = level(x, z), top = Math.max(g, floor - a);
						for (int y = g; y < top; y++) plot.set(x, y, z, look.plinth());
						plot.set(x, top, z, rng.nextInt(3) == 0 ? "gravel" : "cobblestone");
						for (int y = top + 1; y <= top + 3; y++) if (plot.at(x, y, z) == null || plot.at(x, y, z).endsWith("grass") || plot.at(x, y, z).endsWith("fern")) plot.set(x, y, z, "air");
					}
				}
				i += w + rng.nextInt(2);
			}
		}
	}

	// ---- the wall, towers and bridges ---------------------------------------------------------------------------------

	/** The wall's top, by rank: a stockade, a wall, a wall with battlements, a high wall. */
	private int wallTop() {
		return rank == 0 ? 4 : rank == 3 ? 8 : 5;
	}

	private boolean ring(int x, int z) {
		return inside(x, z) && !(inside(x - 1, z) && inside(x + 1, z) && inside(x, z - 1) && inside(x, z + 1));
	}

	private boolean nearGate(int x, int z, int r) {
		for (int[] g : gates) if (Math.abs(x - g[0]) <= r && Math.abs(z - g[1]) <= r) return true;
		return false;
	}

	private void wall() {
		int top = wallTop();
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			if (!ring(x, z)) continue;
			if (use(x, z) == 3) {
				for (int y = 0; y <= top; y++) lay(x, y, z, y < 2 ? "iron_bars" : y == top ? "deepslate_brick_slab[type=bottom]" : "deepslate_bricks");
				continue;
			}
			if (rank == 0) {
				// A stockade: logs side by side, every third a head taller and sharpened.
				boolean tall = Math.floorMod(x + z, 3) == 0;
				for (int y = -3; y <= top - (tall ? 0 : 1); y++) lay(x, y, z, y < 0 ? "cobblestone" : look.log() + "[axis=y]");
				lay(x, top + (tall ? 1 : 0), z, look.wood() + "_fence");
				continue;
			}
			for (int y = -5; y <= top; y++) lay(x, y, z, rng.nextInt(5) == 0 ? "cracked_deepslate_bricks" : y == top - 1 ? "polished_tuff" : "deepslate_bricks");
			// Battlements: a merlon every other block from rank 2, a low parapet below that.
			if (rank >= 2) lay(x, top + 1, z, Math.floorMod(x + z, 2) == 0 ? "deepslate_bricks" : "deepslate_brick_slab[type=bottom]");
			else lay(x, top + 1, z, Math.floorMod(x + z, 3) == 0 ? "deepslate_brick_wall" : "deepslate_brick_slab[type=bottom]");
			if (rank >= 2 && Math.floorMod(x * 3 + z * 7, 23) == 0) lay(x, top + 2, z, Builds.LAMP);
			// A buttress every nine blocks on the inside, so the wall has a shape.
			if (Math.floorMod(x * 2 + z * 3, 9) == 0) for (int[] s : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
				int a = x + s[0], c = z + s[1];
				if (inside(a, c) && inside(a + s[0], c + s[1]) && use(a, c) == 0 && !ring(a, c)) for (int y = 1; y <= top - 2; y++) lay(a, y, c, "deepslate_bricks");
			}
		}
		if (rank >= 1) walk(top);
		for (int n = 0; n < gates.size(); n++) gate(gates.get(n), gateLevel[Math.min(2, n)]);
	}

	/** The walk round the top of the wall, one block wide on its inside, with ladders up to it. */
	private void walk(int top) {
		for (int x = -R; x <= R; x++) for (int z = -R; z <= R; z++) {
			if (!inside(x, z) || ring(x, z) || nearGate(x, z, 8)) continue;
			boolean by = ring(x + 1, z) || ring(x - 1, z) || ring(x, z + 1) || ring(x, z - 1);
			if (!by || use(x, z) == 2 || use(x, z) == 3) continue;
			int g = level(x, z);
			// The walk keeps the wall's own height there.
			int wy = top + Math.max(level(x + 1, z), Math.max(level(x - 1, z), Math.max(level(x, z + 1), level(x, z - 1)))) - g;
			lay(x, wy, z, "deepslate_tile_slab[type=top]");
			for (int y = wy + 1; y <= wy + 3; y++) lay(x, y, z, "air");
			if (Math.floorMod(x + z * 5, 7) == 0) lay(x, wy - 1, z, "deepslate_brick_stairs[facing=" + (ring(x + 1, z) ? "west" : ring(x - 1, z) ? "east" : ring(x, z + 1) ? "north" : "south") + ",half=top]");
		}
		// Ladders up at the four long sides' middles, on the inside face.
		for (int[] l : new int[][] {{R - 1, -22}, {-R + 1, -22}, {-22, -R + 1}, {22, -R + 1}}) {
			int x = l[0], z = l[1];
			if (!inside(x, z) || ring(x, z) || nearGate(x, z, 9) || use(x, z) == 2) continue;
			String f = x == R - 1 ? "west" : x == -R + 1 ? "east" : "south";
			int g = level(x, z), wy = top + Math.max(level(x + 1, z), Math.max(level(x - 1, z), Math.max(level(x, z + 1), level(x, z - 1)))) - g;
			for (int y = 1; y <= wy; y++) lay(x, y, z, "ladder[facing=" + f + "]");
		}
	}

	/** Two square towers with a room over the way through, wide enough for a carriage. gl is the ground at its mouth. */
	private void gate(int[] g, int gl) {
		boolean ns = g[2] == 0;
		int up = rank == 3 ? 3 : 0;
		for (int a = -7; a <= 7; a++) for (int c = -4; c <= 1; c++) {
			int x = g[0] + (ns ? a : c * g[2]), z = g[1] + (ns ? c * g[3] : a);
			int q = Math.abs(a);
			boolean side = q >= 3, rim = q == 7 || q == 3 || c == -4 || c == 1;
			int h = (side ? 13 : 8) + up;
			for (int y = side ? -5 : 1; y <= h; y++) {
				String s = side ? rim ? q != 5 || y % 6 != 4 ? q == 7 && (c == -4 || c == 1) ? "polished_tuff" : "deepslate_bricks" : "light_blue_stained_glass" : y == 9 + up ? Builds.GLOW : y < 1 ? "deepslate_bricks" : "air"
						: y < 5 ? "air" : y == 5 ? "deepslate_tiles" : c == -4 || c == 1 ? y == 7 ? "glass_pane" : "tuff_bricks" : "air";
				if (rank == 0 && !side && y >= 5) s = y == 5 ? look.wood() + "_planks" : y == 6 && (c == -4 || c == 1) ? look.wood() + "_fence" : "air";
				if (rank == 0 && side && y > 6) s = y == 7 && rim ? look.wood() + "_fence" : "air";
				if (rank == 0 && side && y <= 6 && y >= 1 && rim) s = look.log() + "[axis=y]";
				plot.set(x, gl + y, z, s);
			}
			for (int y = gl - 6; y < gl; y++) plot.set(x, y, z, "stone");
			if (!side) {
				plot.set(x, gl, z, "stone_bricks");
				if (rank > 0) {
					plot.set(x, gl + 9 + up, z, "deepslate_tiles");
					plot.set(x, gl + 10 + up, z, c == -4 || c == 1 ? "deepslate_tile_wall" : "air");
				}
				if (c == 1 && q == 2) plot.set(x, gl + 4, z, "deepslate_tile_stairs[facing=" + (ns ? a < 0 ? "west" : "east" : a < 0 ? "north" : "south") + ",half=top]");
				if (q == 0 && c == -1) plot.set(x, gl + 4, z, Builds.HUNG);
			}
		}
		if (rank > 0) for (int s : new int[] {-5, 5}) {
			int x = g[0] + (ns ? s : -g[2] - (g[2] > 0 ? 1 : 0)), z = g[1] + (ns ? -g[3] - (g[3] > 0 ? 1 : 0) : s);
			Builds.spike(new Pen(plot, rng, 0, 0, 0, 0), look, x, gl + 14 + up, z, 3);
		}
		plot.spots.add(new Plot.Spot("gate", g[0] - g[2] * 9, level(g[0] - g[2] * 9, g[1] - g[3] * 9) + 1, g[1] - g[3] * 9, 0, -1));
	}

	/** Where the towers go: the eight corners of the wall at rank 3, four of them at rank 2, and one at the north middle at 3. */
	private void reserveTowers() {
		if (rank < 2) return;
		int[][] all = {{R, -40}, {-R, -40}, {40, R}, {-40, R}, {R, 40}, {-R, 40}, {40, -R}, {-40, -R}, {0, -R}};
		for (int i = 0; i < (rank == 3 ? all.length : 4); i++) {
			int[] t = all[i];
			// Its middle sits on the wall line, a block in from the corner.
			int cx = t[0] - Integer.signum(t[0]) * (Math.abs(t[0]) == R ? 1 : 0), cz = t[1] - Integer.signum(t[1]) * (Math.abs(t[1]) == R ? 1 : 0);
			if (nearGate(cx, cz, 12)) continue;
			towerAt.add(new int[] {cx, cz});
			fill(cx - 5, cz - 5, cx + 5, cz + 5, 2);
		}
	}

	/**
	 * A round tower on the wall: arrow slits, a floor at the wall walk with doors out onto it, and a fighting top with
	 * merlons. A climbing frame runs up its middle; guards climb it to the top and shoot from there.
	 */
	private void towers() {
		int top = wallTop();
		for (int[] t : towerAt) {
			int cx = t[0], cz = t[1], g = level(cx, cz), h = top + 7, id = new Pen(plot, rng, 0, 0, 0, 0).house;
			// The door on the side that looks into the city.
			int ix = -Integer.signum(cx) * (Math.abs(cx) >= Math.abs(cz) ? 1 : 0), iz = -Integer.signum(cz) * (Math.abs(cz) > Math.abs(cx) ? 1 : 0);
			for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
				double r = Math.hypot(dx, dz);
				if (r > 3.6) continue;
				int x = cx + dx, z = cz + dz;
				boolean shell = r > 2.5, middle = dx == 0 && dz == 0;
				boolean door = shell && dx == ix * 3 && dz == iz * 3;
				for (int y = g - 6; y <= g + h + 1; y++) {
					int ly = y - g;
					String s;
					if (ly <= 0) s = ly == 0 && !shell ? look.wood() + "_planks" : "deepslate_bricks";
					else if (ly == h + 1) s = shell ? Math.floorMod(dx + dz, 2) == 0 ? "deepslate_bricks" : "deepslate_brick_slab[type=bottom]" : "air";
					else if (shell) {
						boolean slit = (dx == 0 || dz == 0) && ly % 4 == 2 && ly < h - 1 && !door;
						boolean walkDoor = (ly == top + 1 || ly == top + 2) && (dx == 0 || dz == 0) && !door && inside(cx + Integer.signum(dx) * 5, cz + Integer.signum(dz) * 5);
						s = door && ly <= 2 ? "air" : slit ? "air" : walkDoor ? "air" : ly == h ? "polished_tuff" : rng.nextInt(6) == 0 ? "cracked_deepslate_bricks" : "deepslate_bricks";
					} else if (middle) s = ly <= h ? "scaffolding[distance=0,bottom=false]" : "air";
					else s = ly == top || ly == h ? look.wood() + "_planks" : "air";
					plot.set(x, y, z, s);
				}
			}
			plot.set(cx + ix * 2, g + 3, cz + iz * 2, Builds.HUNG);
			plot.set(cx - ix * 2, g + h - 1, cz - iz * 2, Builds.GLOW);
			if (rank == 3) for (int[] d : new int[][] {{3, 0}, {-3, 0}, {0, 3}, {0, -3}}) plot.set(cx + d[0], g + h + 2, cz + d[1], Builds.LAMP);
			plot.spots.add(new Plot.Spot("ladder", cx, g + h + 1, cz, 0, id));
			plot.spots.add(new Plot.Spot("ladder", cx, g + top + 1, cz, 0, id));
			float[] yaw = {270, 90, 0, 180};
			int[][] posts = {{2, 0}, {-2, 0}, {0, 2}, {0, -2}};
			for (int k = 0; k < 4; k++) plot.spots.add(new Plot.Spot("post", cx + posts[k][0], g + h + 1, cz + posts[k][1], yaw[k], id));
			towers++;
		}
	}

	/**
	 * Covered bridges between the upper floors of houses that face each other across a street: a second street in the air.
	 * A door is cut in each upper storey; the deck steps if one house stands higher; from rank 2 it has a roof on posts.
	 */
	private void bridges() {
		if (rank == 0) return;
		int chance = rank == 1 ? 35 : rank == 2 ? 60 : 100;
		java.util.Set<Integer> done = new java.util.HashSet<>();
		for (int si = 0; si < streets.size(); si++) {
			Street s = streets.get(si);
			boolean alongX = s.z0 == s.z1;
			int c0 = alongX ? s.z0 : s.x0;
			for (Home a : homes) {
				if (a.street != si || a.side != -1 || a.form == 3) continue;
				for (Home b : homes) {
					if (b.street != si || b.side != 1 || b.form == 3) continue;
					int lo = Math.max(a.at, b.at) + 1, hi = Math.min(a.at + a.w - 1, b.at + b.w - 1) - 1;
					if (hi < lo || done.contains(a.id) || done.contains(b.id) || Math.abs(a.floor - b.floor) > 3 || rng.nextInt(100) >= chance) continue;
					int m = (lo + hi) / 2;
					int pa = c0 - (s.half + 3) + (a.form != 1 ? 1 : 0), pb = c0 + (s.half + 3) - (b.form != 1 ? 1 : 0);
					int ya = a.floor + 4, yb = b.floor + 4, len = pb - pa - 1;
					boolean room = true;
					for (int k = 0; k < len && room; k++) {
						int p = pa + 1 + k, y = ya + Math.round((yb - ya) * (k + 1f) / (len + 1));
						for (int q = m - 1; q <= m + 1; q++) if (y - level(alongX ? q : p, alongX ? p : q) - 1 < (s.half > 1 ? 4 : 2)) room = false;
					}
					if (!room) continue;
					bridge(alongX, pa, pb, m, ya, yb, a.id, true, true);
					done.add(a.id);
					done.add(b.id);
					break;
				}
			}
			// A house with nobody opposite reaches across to a landing on posts, with a ladder down: the high road goes on.
			for (Home h : homes) {
				if (h.street != si || h.form == 3 || done.contains(h.id) || rng.nextInt(100) >= chance / 2 + (rank == 3 ? 50 : 0)) continue;
				int m = h.at + h.w / 2, y = h.floor + 4, near = c0 + h.side * (s.half + 3) - h.side * (h.form != 1 ? 1 : 0), far = c0 - h.side * (s.half + 3);
				boolean room = true;
				for (int p = Math.min(near, far) + 1; p < Math.max(near, far) && room; p++) for (int q = m - 1; q <= m + 1; q++) if (y - level(alongX ? q : p, alongX ? p : q) - 1 < (s.half > 1 ? 4 : 2)) room = false;
				for (int p = far - h.side * 0; Math.abs(p - far) <= 2 && room; p += h.side) for (int q = m - 1; q <= m + 1; q++) {
					int gx = alongX ? q : p, gz = alongX ? p : q;
					if (!inside(gx, gz) || use(gx, gz) != 0 && use(gx, gz) != 1) room = false;
				}
				// The landing stands on the verge, never in the carriageway.
				int lp = far + h.side;
				if (!room || use(alongX ? m : lp, alongX ? lp : m) == 1 && s.half > 1) continue;
				if (h.side < 0) bridge(alongX, near, far, m, y, y, h.id, true, false);
				else bridge(alongX, far, near, m, y, y, h.id, false, true);
				done.add(h.id);
			}
		}
	}

	private void bridge(boolean alongX, int pa, int pb, int m, int ya, int yb, int house, boolean doorA, boolean doorB) {
		String wood = look.wood();
		int len = pb - pa - 1;
		java.util.function.BiConsumer<int[], String> at = (pq, id) -> plot.set(alongX ? pq[1] : pq[0], pq[2], alongX ? pq[0] : pq[1], id);
		String toA = alongX ? "north" : "west", toB = alongX ? "south" : "east";
		// The doors: each opens into its own house.
		for (int[] d : new int[][] {{pa, ya, 0}, {pb, yb, 1}}) {
			if (d[2] == 0 ? !doorA : !doorB) {
				// A landing: two posts under the deck's end, a third behind the ladder, the ladder down to the street.
				int lp = d[2] == 0 ? pa + 1 : pb - 1, back = d[0];
				for (int q : new int[] {m - 1, m + 1}) for (int y = level(alongX ? q : lp, alongX ? lp : q) - 2; y < d[1]; y++) at.accept(new int[] {lp, q, y}, look.log() + "[axis=y]");
				for (int y = level(alongX ? m : back, alongX ? back : m) - 2; y <= d[1] + 1; y++) at.accept(new int[] {back, m, y}, look.log() + "[axis=y]");
				at.accept(new int[] {back, m, d[1] + 2}, Builds.LAMP);
				int g = level(alongX ? m : lp, alongX ? lp : m);
				for (int y = g + 1; y <= d[1]; y++) at.accept(new int[] {lp, m, y}, "ladder[facing=" + (d[2] == 0 ? toB : toA) + "]");
				plot.spots.add(new Plot.Spot("ladder", alongX ? m : lp, d[1] + 1, alongX ? lp : m, 0, house));
				continue;
			}
			String f = d[2] == 0 ? toA : toB;
			at.accept(new int[] {d[0], m, d[1] + 1}, wood + "_door[facing=" + f + ",half=lower,hinge=left,open=false]");
			at.accept(new int[] {d[0], m, d[1] + 2}, wood + "_door[facing=" + f + ",half=upper,hinge=left,open=false]");
			int in = d[2] == 0 ? d[0] - 1 : d[0] + 1;
			at.accept(new int[] {in, m, d[1] + 1}, "air");
			at.accept(new int[] {in, m, d[1] + 2}, "air");
		}
		for (int k = 0; k < len; k++) {
			int p = pa + 1 + k, y = ya + Math.round((yb - ya) * (k + 1f) / (len + 1));
			for (int q = m - 1; q <= m + 1; q++) {
				boolean rim = q != m;
				at.accept(new int[] {p, q, y}, rim ? "stripped_" + look.log() + "[axis=" + (alongX ? "z" : "x") + "]" : wood + "_planks");
				for (int i = 1; i <= 3; i++) at.accept(new int[] {p, q, y + i}, "air");
				if (rim) at.accept(new int[] {p, q, y + 1}, wood + "_fence");
				if (rank >= 2) {
					if (rim && k % 2 == 0) for (int i = 1; i <= 3; i++) at.accept(new int[] {p, q, y + i}, wood + "_fence");
					at.accept(new int[] {p, q, y + 4}, look.roof() + "_slab[type=bottom]");
				}
				int gx = alongX ? q : p, gz = alongX ? p : q;
				if (Math.abs(gx) <= R && Math.abs(gz) <= R && use(gx, gz) == 0) use[gx + R][gz + R] = 2;
			}
			// Brackets under both ends, a lamp under the middle.
			if (k == 0 || k == len - 1) for (int q = m - 1; q <= m + 1; q++) at.accept(new int[] {p, q, y - 1}, wood + "_stairs[facing=" + (k == 0 ? toB : toA) + ",half=top]");
			if (k == len / 2) at.accept(new int[] {p, m, y - 1}, Builds.HUNG);
		}
		// The ladder comes up through the deck at a landing.
		if (!doorA) at.accept(new int[] {pa + 1, m, ya}, "ladder[facing=" + toB + "]");
		if (!doorB) at.accept(new int[] {pb - 1, m, yb}, "ladder[facing=" + toA + "]");
		int mid = pa + 1 + len / 2, my = ya + Math.round((yb - ya) * (len / 2 + 1f) / (len + 1)) + 1;
		int x = alongX ? m : mid, z = alongX ? mid : m;
		plot.spots.add(new Plot.Spot("walk", x, my, z, alongX ? 90 : 0, house));
		plot.spots.add(new Plot.Spot("post", x, my, z, alongX ? 0 : 90, house));
		bridges++;
	}

	private void fittings() {
		// Lamp posts down the streets, each where a verge meets the paving; a poor town has half as many.
		int n = 0, every = rank == 0 ? 22 : 11;
		for (Street s : streets) {
			boolean alongX = s.z0 == s.z1;
			for (int i = (alongX ? s.x0 : s.z0) + 4; i < (alongX ? s.x1 : s.z1) - 1; i += every) {
				int off = (n++ & 1) == 0 ? s.half + 1 : -s.half - 1, x = alongX ? i : s.x0 + off, z = alongX ? s.z0 + off : i;
				if (Math.abs(x) >= R - 5 || Math.abs(z) >= R - 5 || use(x, z) != 0) continue;
				lay(x, 1, z, "polished_deepslate_wall");
				for (int y = 2; y <= 4; y++) lay(x, y, z, look.wood() + "_fence");
				lay(x, 5, z, "blue_stained_glass");
				lay(x, 6, z, "deepslate_tile_slab[type=bottom]");
				plot.spots.add(new Plot.Spot("lamp", x, level(x, z) + 5, z, 0, -1));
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
				lay(x, 1, z, heap[rng.nextInt(heap.length)]);
				use[x + R][z + R] = 2;
			}
		}
		// What is left over is used: kitchen gardens, trees, wood stacks.
		for (int t = 0; t < 900; t++) {
			int x = rng.nextInt(2 * R - 8) - R + 4, z = rng.nextInt(2 * R - 8) - R + 4, k = rng.nextInt(10);
			if (!inside(x - 7, z - 7) || !inside(x + 7, z + 7) || !inside(x - 7, z + 7) || !inside(x + 7, z - 7)) continue;
			if (k < 4 && free(x - 1, z - 1, x + 7, z + 5)) {
				fill(x, z, x + 6, z + 4, 2);
				// A garden is dug level, so its water stays put.
				int gy = level(x + 3, z + 2);
				for (int a = 0; a <= 6; a++) for (int c = 0; c <= 4; c++) {
					boolean rim = a == 0 || c == 0 || a == 6 || c == 4;
					for (int y = level(x + a, z + c); y < gy; y++) plot.set(x + a, y, z + c, "dirt");
					for (int y = gy + 2; y <= level(x + a, z + c) + 2; y++) plot.set(x + a, y, z + c, "air");
					plot.set(x + a, gy, z + c, rim ? "coarse_dirt" : c == 2 ? "water" : "farmland[moisture=7]");
					plot.set(x + a, gy + 1, z + c, rim ? a == 3 && c == 0 ? look.wood() + "_fence_gate[facing=north]" : look.wood() + "_fence" : c == 2 ? "air" : (k & 1) == 0 ? "wheat[age=7]" : "carrots[age=7]");
				}
				plot.spots.add(new Plot.Spot("garden", x + 3, level(x + 3, z - 1) + 1, z - 1, 0, -1));
			} else if (k >= 7 && free(x - 3, z - 3, x + 3, z + 3)) {
				fill(x - 1, z - 1, x + 1, z + 1, 2);
				int h = 5 + rng.nextInt(3), g = level(x, z);
				for (int y = 1; y <= h; y++) plot.set(x, g + y, z, look.log() + "[axis=y]");
				for (int a = -3; a <= 3; a++) for (int b = -2; b <= 3; b++) for (int c = -3; c <= 3; c++) {
					if (a * a + b * b * 1.8 + c * c < 8 + rng.nextInt(4) && plot.at(x + a, g + h + b, z + c) == null) plot.set(x + a, g + h + b, z + c, look.wood().equals("spruce") ? "spruce_leaves[persistent=true]" : look.wood() + "_leaves[persistent=true]");
				}
			}
		}
	}
}
