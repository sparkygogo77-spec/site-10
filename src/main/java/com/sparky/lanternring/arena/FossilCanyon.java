package com.sparky.lanternring.arena;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.IntBinaryOperator;

/**
 * The T-rex arena J's round arena-1 picked (B, Fossil canyon; `handovers/open/arena/arenagen.py` arena_b): a winding
 * canyon about 200 long and 34-42 wide under the land, falling 12 blocks from end to end so the slide gains speed
 * downhill, a vaulted roof about 36 up, overhung wall feet, a stream down the middle that ends in a pool, a giant
 * ribcage of bone arching across the middle (web anchors), three slots in the walls 3 wide (too narrow for the rex),
 * three light shafts down to the stream (falls end in water) and a skull at the high end. The way in: a ramp tunnel
 * from the skull's back up to the surface, coming out among fossil ribs in the ground. The rex waits at the low end.
 * <p>
 * No game classes here: everything is a pure function of the world seed and the site, plus the land height of the
 * column being asked about (the only thing the tunnel and shafts need), so each chunk carves its own part
 * ({@link FossilCanyonCarve}) and the pieces meet; a test runs it with no game.
 */
public final class FossilCanyon {
	/** What a block becomes. */
	public static final int LEAVE = 0, AIR = 1, WATER = 2, BONE = 3;

	public static final int HALF_LEN = 100;
	/** Floor height at the high (skull) end and its fall per block along the canyon. */
	public static final double FLOOR_HI = 14, FALL = 0.06;
	public static final double VAULT = 36;
	static final int RIBS = 11, RIB_STEP = 9;
	static final double RIB_R = 1.6, SPINE_R = 2.0;
	static final double TUNNEL_SLOPE = 0.55, TUNNEL_HALF = 2.6, TUNNEL_H = 5;
	public static final int TUNNEL_LEN = 170;
	/** How far anything of the arena reaches from its middle (for the chunk test and the site margin). */
	public static final int REACH = HALF_LEN + 14 + TUNNEL_LEN + 12;

	public final int cx, cz;
	final long seed;
	final double cos, sin, amp, ph1, ph2;
	final double skullU, skullY, skullV;
	private final List<double[]> bones = new ArrayList<>();   // capsules: ax, ay, az, bx, by, bz, r (world)
	private final List<double[]> anchors = new ArrayList<>(); // world points a web rope can hang from
	private final double[][] shafts;                          // x, z of the light shafts

	public FossilCanyon(long worldSeed, int cx, int cz) {
		this.cx = cx;
		this.cz = cz;
		this.seed = worldSeed ^ (cx * 49979687L) ^ (cz * 86028121L) ^ 0x4672_6578L;
		Random r = new Random(seed);
		double yaw = r.nextDouble() * Math.PI * 2;
		cos = Math.cos(yaw);
		sin = Math.sin(yaw);
		amp = 18 + r.nextDouble() * 6;
		ph1 = r.nextDouble() * Math.PI * 2;
		ph2 = r.nextDouble() * Math.PI * 2;
		// The ribcage: arches across the canyon, a spine along their tops.
		double[] prevTop = null;
		int ribStart = -((RIBS - 1) * RIB_STEP) / 2 + (r.nextInt(11) - 5);
		for (int i = 0; i < RIBS; i++) {
			double u = ribStart + i * RIB_STEP;
			double c = centre(u), hw = halfWidth(u) + 2, f = floor(u);
			double hgt = 30 - Math.abs(i - (RIBS - 1) / 2.0) * 2.5;
			double[] prev = null;
			for (int s = 0; s <= 24; s++) {
				double t = s * Math.PI / 24;
				double[] p = world(u, f + hgt * Math.sin(t), c - hw * Math.cos(t));
				if (prev != null) bones.add(capsule(prev, p, RIB_R));
				if (s % 4 == 2) anchors.add(p);
				prev = p;
			}
			double[] top = world(u, f + hgt, c);
			anchors.add(top);
			if (prevTop != null) bones.add(capsule(prevTop, top, SPINE_R));
			prevTop = top;
		}
		skullU = -HALF_LEN + 2;
		skullV = centre(skullU);
		skullY = floor(skullU) + 9;
		anchors.add(world(skullU, skullY + 9, skullV));
		shafts = new double[3][];
		double[] su = {-60, -5, 50};
		for (int i = 0; i < 3; i++) {
			double u = su[i] + (r.nextInt(9) - 4);
			shafts[i] = world(u, 0, centre(u));
		}
	}

	// ---- the plan (u along the canyon from the skull end -HALF_LEN to the low end +HALF_LEN, v across) ----------

	public double centre(double u) {
		return amp * Math.sin(u / 40.0 + ph1);
	}

	public double halfWidth(double u) {
		return 17 + 4 * Math.sin(u / 23.0 + ph2);
	}

	/** The floor's top block y at u (the canyon falls toward +u). */
	public double floor(double u) {
		return FLOOR_HI - (u + HALF_LEN) * FALL;
	}

	double[] world(double u, double y, double v) {
		return new double[] {cx + u * cos - v * sin, y, cz + u * sin + v * cos};
	}

	double u(double x, double z) {
		return (x - cx) * cos + (z - cz) * sin;
	}

	double v(double x, double z) {
		return -(x - cx) * sin + (z - cz) * cos;
	}

	// ---- one block -------------------------------------------------------------------------------------

	/**
	 * What (x, y, z) becomes: {@link #AIR}, {@link #WATER}, {@link #BONE} or {@link #LEAVE}. {@code surface} gives the
	 * land's top block y of a column (used by the tunnel and the light shafts only).
	 */
	public int kind(int x, int y, int z, IntBinaryOperator surface) {
		return kind(x, y, z, surface, bones);
	}

	int kind(int x, int y, int z, IntBinaryOperator surface, List<double[]> bs) {
		double px = x + 0.5, pz = z + 0.5;
		double u = u(px, pz), v = v(px, pz);
		for (double[] b : bs) if (dist2(b, px, y + 0.5, pz) < b[6] * b[6]) return BONE;
		int t = tunnel(x, y, z, u, v, surface);
		if (t == AIR) return AIR;   // the tunnel goes in through the back of the skull
		int skull = skull(u, y, v);
		if (skull != LEAVE) return skull;
		if (t != LEAVE) return t;
		int c = canyon(x, y, z, u, v);
		if (c != LEAVE) return c;
		for (double[] s : shafts) {
			double dx = px - s[0], dz = pz - s[2];
			if (dx * dx + dz * dz < 2.2 * 2.2 && y > floor(u(s[0], s[2])) + 20 && y <= surface.applyAsInt(x, z)) return AIR;
		}
		return LEAVE;
	}

	/** The canyon itself: air, the stream and the pool. */
	int canyon(int x, int y, int z, double u, double v) {
		double au = Math.abs(u);
		if (au > HALF_LEN + 6) return LEAVE;
		double f = floor(u), h = y - f, d = Math.abs(v - centre(u));
		double w = halfWidth(u) + 2.5 * noise(x, y, z, 9, 1);
		if (au > HALF_LEN - 15) w *= Math.sqrt(Math.max(0, 1 - Math.pow((au - (HALF_LEN - 15)) / 21.0, 2)));
		if (w <= 1) return LEAVE;
		// The stream down the middle (2 deep) and the pool at the low end (3 deep).
		boolean pool = u > HALF_LEN - 26 && d < w * 0.7;
		if (h <= 0 && (pool ? h > -3 : d < 2.2 && h > -2) && d < w) return WATER;
		if (h < 1) return LEAVE;
		double width = Math.max(h <= 5 ? w + 4 : 0, w + h / 3.2);   // overhung wall feet, then walls leaning back
		if (d < width && h < VAULT - 14 * Math.pow(d / (w + 8), 2) + 3 * noise(x, y, z, 13, 2)) return AIR;
		// Three slots 3 wide into the walls, too narrow for the rex.
		for (int i = 0; i < 3; i++) {
			double su = -50 + i * 45, side = i % 2 == 0 ? 1 : -1;
			if (Math.abs(u - su) < 1.5 && h <= 5) {
				double out = (v - centre(su)) * side;
				if (out > halfWidth(su) - 2 && out < halfWidth(su) + 12) return AIR;
			}
		}
		return LEAVE;
	}

	/** The skull at the high end: a bone shell, hollow, its mouth open toward the canyon, eye holes, teeth. */
	int skull(double u, int y, double v) {
		double du = u - skullU, dv = v - skullV, dy = y + 0.5 - skullY;
		double outer = sq(du / 12) + sq(dv / 11) + sq(dy / 9);
		if (outer >= 1) return LEAVE;
		double inner = sq(du / 10) + sq(dv / 9) + sq(dy / 7);
		boolean mouth = du > 3 && dy > -6 && dy < 4;
		boolean tooth = mouth && du > 7 && dy > 0.5 && dy < 3.5 && Math.abs(dv - Math.round(dv / 3) * 3) < 0.7;
		if (tooth) return BONE;
		if (inner < 1 || mouth) return AIR;
		for (int s = -1; s <= 1; s += 2) if (sq(du - 4) + sq(dv - 5 * s) + sq(dy - 4) < 2.4 * 2.4) return AIR;   // eyes
		return BONE;
	}

	/**
	 * The way in: a ramp 5 wide and 5 high from the skull's back, rising {@link #TUNNEL_SLOPE} a block, wiggling a
	 * little, until it comes out of the land; fossil ribs stand round it where it nears the top.
	 */
	int tunnel(int x, int y, int z, double u, double v, IntBinaryOperator surface) {
		double s = (skullU - 8) - u;   // distance back from the skull
		if (s < -10 || s > TUNNEL_LEN) return LEAVE;
		double vt = skullV + 5 * Math.sin(s / 25), dv = Math.abs(v - vt);
		if (dv > TUNNEL_HALF + 1.4) return LEAVE;
		double fr = skullY - 6 + Math.max(0, s) * TUNNEL_SLOPE;
		int top = surface.applyAsInt(x, z);
		if (fr < top && dv < TUNNEL_HALF && y > fr && y <= fr + TUNNEL_H) return AIR;
		// Fossil ribs every 6 blocks near the surface: a hoop round the tunnel that stands up out of the ground.
		if (fr > top - 12 && Math.floorMod((int) Math.floor(s), 6) < 2 && y <= top + 3) {
			boolean side = dv >= TUNNEL_HALF && y > fr - 1 && y <= fr + TUNNEL_H + 1.2;
			boolean over = dv < TUNNEL_HALF + 1.4 && y > fr + TUNNEL_H && y <= fr + TUNNEL_H + 1.2;
			if (side || over) return BONE;
		}
		return LEAVE;
	}

	// ---- for the carver and the tests -------------------------------------------------------------------

	/** Bone capsules that can touch the 16 x 16 columns from (x0, z0), with {@code pad} blocks to spare. */
	List<double[]> bonesNear(int x0, int z0, int pad) {
		List<double[]> out = new ArrayList<>();
		for (double[] b : bones) {
			double r = b[6] + pad;
			if (Math.max(b[0], b[3]) + r >= x0 && Math.min(b[0], b[3]) - r <= x0 + 15
					&& Math.max(b[2], b[5]) + r >= z0 && Math.min(b[2], b[5]) - r <= z0 + 15) out.add(b);
		}
		return out;
	}

	/** False if nothing of the arena can reach column (x, z). */
	public boolean columnNear(int x, int z) {
		double px = x + 0.5, pz = z + 0.5, u = u(px, pz), v = v(px, pz);
		if (Math.abs(u) <= HALF_LEN + 8 && Math.abs(v - centre(u)) < halfWidth(u) + 3 + 12 + 14) return true;
		double s = (skullU - 8) - u;
		if (s >= -22 && s <= TUNNEL_LEN + 2 && Math.abs(v - skullV) < 12) return true;
		for (double[] sh : shafts) if (Math.hypot(px - sh[0], pz - sh[2]) < 4) return true;
		return false;
	}

	/** The lowest y anything is carved at, and the top of the canyon's own vault (the tunnel and shafts go higher). */
	public int minY() {
		return (int) Math.floor(floor(HALF_LEN)) - 4;
	}

	public int vaultTop() {
		return (int) Math.ceil(FLOOR_HI + VAULT + 4);
	}

	/** The highest the tunnel's ramp gets. */
	public int tunnelTop() {
		return (int) Math.ceil(skullY - 6 + TUNNEL_LEN * TUNNEL_SLOPE + TUNNEL_H + 2);
	}

	/** Where the T-rex should stand: the floor at the low end, by the pool ({x, y, z}, y the first air). */
	public int[] rexSpawn() {
		double u = HALF_LEN - 34;
		double[] p = world(u, 0, centre(u) + halfWidth(u) * 0.4);
		return new int[] {(int) Math.floor(p[0]), (int) Math.ceil(floor(u) + 1), (int) Math.floor(p[2])};
	}

	/** Where a player comes in: inside the skull ({x, y, z}), and the tunnel's far end at a given land height. */
	public int[] skullInside() {
		double[] p = world(skullU, 0, skullV);
		return new int[] {(int) Math.floor(p[0]), (int) Math.floor(skullY - 5), (int) Math.floor(p[2])};
	}

	/** The point on the tunnel's centre line {@code s} blocks back from the skull ({x, ramp floor y, z}). */
	public double[] tunnelAt(double s) {
		double[] p = world(skullU - 8 - s, skullY - 6 + Math.max(0, s) * TUNNEL_SLOPE, skullV + 5 * Math.sin(s / 25));
		return p;
	}

	/** A floor spot at u along and fv of the half width across ({x, y, z}). */
	public double[] floorAt(double u, double fv) {
		double[] p = world(u, Math.ceil(floor(u) + 1), centre(u) + fv * halfWidth(u));
		return p;
	}

	/** The points a web rope can hang from: along every rib, on the spine, the skull's crown. */
	public List<double[]> anchors() {
		return anchors;
	}

	public double ribStartU() {
		return u(bones.get(0)[0], bones.get(0)[2]);
	}

	// ---- small maths ----------------------------------------------------------------------------------

	private static double[] capsule(double[] a, double[] b, double r) {
		return new double[] {a[0], a[1], a[2], b[0], b[1], b[2], r};
	}

	static double dist2(double[] c, double x, double y, double z) {
		double ux = c[3] - c[0], uy = c[4] - c[1], uz = c[5] - c[2];
		double l2 = ux * ux + uy * uy + uz * uz;
		double t = l2 == 0 ? 0 : Math.max(0, Math.min(1, ((x - c[0]) * ux + (y - c[1]) * uy + (z - c[2]) * uz) / l2));
		double dx = x - (c[0] + ux * t), dy = y - (c[1] + uy * t), dz = z - (c[2] + uz * t);
		return dx * dx + dy * dy + dz * dz;
	}

	private static double sq(double a) {
		return a * a;
	}

	/** Smooth value noise in -1..1 with lattice cells {@code cell} blocks across. */
	double noise(double x, double y, double z, double cell, int salt) {
		x /= cell;
		y /= cell;
		z /= cell;
		int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
		double fx = smooth(x - ix), fy = smooth(y - iy), fz = smooth(z - iz);
		double v = 0;
		for (int c = 0; c < 8; c++) {
			int ox = c & 1, oy = (c >> 1) & 1, oz = (c >> 2) & 1;
			double w = (ox == 1 ? fx : 1 - fx) * (oy == 1 ? fy : 1 - fy) * (oz == 1 ? fz : 1 - fz);
			v += w * ((hash(ix + ox + salt * 7, iy + oy, iz + oz - salt * 13) >>> 11) / (double) (1L << 52) * 2 - 1);
		}
		return v;
	}

	private static double smooth(double t) {
		return t * t * (3 - 2 * t);
	}

	public long hash(int x, int y, int z) {
		long h = seed ^ (x * 3129871L) ^ (z * 116129781L) ^ (long) y * 0x2545F4914F6CDD1DL;
		h = (h ^ (h >>> 33)) * 0xff51afd7ed558ccdL;
		h = (h ^ (h >>> 33)) * 0xc4ceb9fe1a85ec53L;
		return (h ^ (h >>> 33)) & Long.MAX_VALUE;
	}
}
