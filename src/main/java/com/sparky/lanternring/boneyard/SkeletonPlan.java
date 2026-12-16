package com.sparky.lanternring.boneyard;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/**
 * The shape of one giant dead beast, as a list of simple solids in world space: bones are capsules and shells, tunnels and
 * chambers are capsules and shells of air, and the rest (chests, treasure, skulls, webs, who lives there) are points. Every
 * chunk the skeleton touches draws the same list clipped to itself, so a 130-block body comes out whole however the chunks
 * arrive.
 *
 * <p>The body lies along u (tail at -u, snout at +u), v is across it, h is height over the ground under the spine. The beast
 * lies on its belly, half sunk: the tail runs into the earth, the ribs arch 20+ blocks over a sunken belly pit, the neck
 * comes down to a skull resting on its lower jaw with the mouth open. Inside: the mouth leads into the skull; the spinal canal
 * runs from the back of the skull up the neck and along the back to the hips; under the hips a vault where something sleeps on
 * what it took. Two winding tunnels reach the vault from the belly pit, and a ramp from the hip bowl.
 */
final class SkeletonPlan {
	static final int BONE = 0, AIR = 1, HOARD = 2, POINT = 3, MOSS = 4;
	static final int CAPSULE = 0, SHELL = 1;
	/** What a point is. */
	static final int CHEST_SKULL = 0, CHEST_BELLY = 1, CHEST_HOARD = 2, PICKER = 3, LURKER = 4, HOARDER = 5, SKULL = 6, WEB = 7,
			CANDLE = 8, SOUL_LANTERN = 9, BONE_PILE = 10, COARSE = 11;

	/** One solid: a capsule from a to b with radius r0 to r1, or an ellipsoid (centre a, radii r0 along u, r1 across, r2 up). */
	static final class Op {
		final int kind, shape;
		final double ax, ay, az, bx, by, bz, r0, r1, r2;
		/** Ellipsoids turn with the body. */
		final double cos, sin;
		/** Air below this height is left alone (a flat floor). */
		final int floor;
		final int x0, y0, z0, x1, y1, z1;
		/** Points: what it is. */
		final int what;

		Op(int kind, int shape, double[] a, double[] b, double r0, double r1, double r2, double cos, double sin, int floor, int what) {
			this.kind = kind;
			this.shape = shape;
			ax = a[0];
			ay = a[1];
			az = a[2];
			bx = b[0];
			by = b[1];
			bz = b[2];
			this.r0 = r0;
			this.r1 = r1;
			this.r2 = r2;
			this.cos = cos;
			this.sin = sin;
			this.floor = floor;
			this.what = what;
			double r = shape == SHELL ? Math.max(r0, Math.max(r1, r2)) : Math.max(r0, r1);
			x0 = Mth.floor(Math.min(ax, bx) - r - 1);
			y0 = Math.max(floor, Mth.floor(Math.min(ay, by) - r - 1));
			z0 = Mth.floor(Math.min(az, bz) - r - 1);
			x1 = Mth.ceil(Math.max(ax, bx) + r + 1);
			y1 = Mth.ceil(Math.max(ay, by) + r + 1);
			z1 = Mth.ceil(Math.max(az, bz) + r + 1);
		}

		boolean touches(BoundingBox box) {
			return x1 >= box.minX() && x0 <= box.maxX() && y1 >= box.minY() && y0 <= box.maxY() && z1 >= box.minZ() && z0 <= box.maxZ();
		}

		/** Is the middle of block (x, y, z) inside? */
		boolean inside(int x, int y, int z) {
			if (y < floor) return false;
			double px = x + 0.5, py = y + 0.5, pz = z + 0.5;
			if (shape == SHELL) {
				double dx = px - ax, dz = pz - az;
				double u = dx * cos + dz * sin, v = -dx * sin + dz * cos, h = py - ay;
				return u * u / (r0 * r0) + v * v / (r1 * r1) + h * h / (r2 * r2) <= 1;
			}
			double ex = bx - ax, ey = by - ay, ez = bz - az, len2 = ex * ex + ey * ey + ez * ez;
			double t = len2 < 1e-6 ? 0 : Mth.clamp(((px - ax) * ex + (py - ay) * ey + (pz - az) * ez) / len2, 0, 1);
			double qx = ax + ex * t - px, qy = ay + ey * t - py, qz = az + ez * t - pz, r = r0 + (r1 - r0) * t;
			return qx * qx + qy * qy + qz * qz <= r * r;
		}

		/** The way a bone runs, for its grain. */
		Direction.Axis axis() {
			double ex = Math.abs(bx - ax), ey = Math.abs(by - ay), ez = Math.abs(bz - az);
			if (shape == SHELL) return Direction.Axis.Y;
			return ey >= ex && ey >= ez ? Direction.Axis.Y : ex >= ez ? Direction.Axis.X : Direction.Axis.Z;
		}

		BlockPos at() {
			return BlockPos.containing(ax, ay, az);
		}
	}

	final List<Op> ops = new ArrayList<>();
	final long seed;
	private final int cx, cz, gx0, gz0, step, n;
	private final int[] heights;
	private final double yaw, cos, sin, s;
	private final RandomSource random;

	SkeletonPlan(int cx, int cz, long seed, float yaw, float scale, int gx0, int gz0, int step, int n, int[] heights) {
		this.cx = cx;
		this.cz = cz;
		this.seed = seed;
		this.yaw = yaw;
		this.cos = Math.cos(yaw);
		this.sin = Math.sin(yaw);
		this.s = scale;
		this.gx0 = gx0;
		this.gz0 = gz0;
		this.step = step;
		this.n = n;
		this.heights = heights;
		this.random = RandomSource.create(seed);
		build();
	}

	/** Every grid point's height of the land, read before anything was built. */
	double ground(double x, double z) {
		double fx = Mth.clamp((x - gx0) / step, 0, n - 1.001), fz = Mth.clamp((z - gz0) / step, 0, n - 1.001);
		int i = (int) fx, j = (int) fz;
		double a = heights[i * n + j], b = heights[(i + 1) * n + j], c = heights[i * n + j + 1], d = heights[(i + 1) * n + j + 1];
		fx -= i;
		fz -= j;
		return Mth.lerp(fz, Mth.lerp(fx, a, b), Mth.lerp(fx, c, d));
	}

	/** World x, z of a point on the body. */
	private double wx(double u, double v) {
		return cx + (u * cos - v * sin) * s;
	}

	private double wz(double u, double v) {
		return cz + (u * sin + v * cos) * s;
	}

	/** A point h over the land under the spine at u. */
	double[] at(double u, double v, double h) {
		double x = wx(u, v), z = wz(u, v);
		return new double[] {x, ground(wx(u, 0), wz(u, 0)) + h * s, z};
	}

	/** A point h over the land right under it. */
	double[] here(double u, double v, double h) {
		double x = wx(u, v), z = wz(u, v);
		return new double[] {x, ground(x, z) + h * s, z};
	}

	private void bone(double[] a, double[] b, double r0, double r1) {
		ops.add(new Op(BONE, CAPSULE, a, b, r0 * s, r1 * s, 0, 0, 0, Integer.MIN_VALUE, 0));
	}

	private void air(double[] a, double[] b, double r0, double r1) {
		ops.add(new Op(AIR, CAPSULE, a, b, r0 * s, r1 * s, 0, 0, 0, Integer.MIN_VALUE, 0));
	}

	/** A shell: ellipsoid centred at c, radii ru along the body, rv across, rh up. */
	private void shell(int kind, double[] c, double ru, double rv, double rh, int floor) {
		ops.add(new Op(kind, SHELL, c, c, ru * s, rv * s, rh * s, cos, sin, floor, 0));
	}

	private void point(int what, double[] p) {
		ops.add(new Op(POINT, CAPSULE, p, p, 0, 0, 0, 0, 0, Integer.MIN_VALUE, what));
	}

	/** A bent bone through the given points, thinning from r0 to r1. */
	private void chain(double r0, double r1, double[]... p) {
		for (int i = 0; i + 1 < p.length; i++) bone(p[i], p[i + 1], Mth.lerp(i / (double) (p.length - 1), r0, r1), Mth.lerp((i + 1) / (double) (p.length - 1), r0, r1));
	}

	private void tunnel(double r, double[]... p) {
		for (int i = 0; i + 1 < p.length; i++) air(p[i], p[i + 1], r, r);
	}

	private static double smooth(double t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	// ---------------------------------------------------------------- the body

	/** How high the spine runs over the land at u: sunk at the tail, highest over the ribs, down to the skull. */
	double spineH(double u) {
		if (u < -22) return Mth.lerp(smooth((u + 62) / 40), -5, 12);
		if (u < 22) return 12 + 10 * Math.sin(Math.PI * (u + 22) / 44);
		return Mth.lerp(smooth((u - 22) / 18), 12, 4.5);
	}

	private double curl, neckBend;

	double spineV(double u) {
		if (u < -22) return curl * Math.pow(smooth((-22 - u) / 40), 2);
		if (u > 22) return neckBend * smooth((u - 22) / 18);
		return 0;
	}

	double[] spine(double u, double up) {
		return at(u, spineV(u), spineH(u) + up);
	}

	private void build() {
		curl = (random.nextBoolean() ? 1 : -1) * (6 + random.nextDouble() * 8);
		neckBend = (random.nextDouble() - 0.5) * 6;
		vertebrae();
		ribs();
		hips();
		limbs();
		skull();
		inside();
	}

	private void vertebrae() {
		for (double u = -62; u <= 40; u += 3.2) {
			double back = u >= -22 && u <= 22 ? Math.sin(Math.PI * (u + 22) / 44) : 0;
			double rc = u < -22 ? Mth.lerp(smooth((u + 62) / 40), 0.9, 2.4) : u > 22 ? 2.2 : 2.7;
			bone(spine(u - 1.2, 0), spine(u + 1.2, 0), rc, rc);
			// The disc between: thinner, so the gaps show from outside but the canal floor runs on.
			if (u + 3.2 <= 40) bone(spine(u + 1.2, 0), spine(u + 2.0, 0), rc * 0.82, rc * 0.82);
			// Spines up the back, leaning to the tail; short over the neck, none at the tail tip.
			double len = u < -22 ? Mth.lerp(smooth((u + 62) / 40), 0, 4) : u > 22 ? 2.5 : 4 + 4.5 * back;
			if (len > 0.8) {
				double[] top = spine(u, rc - 0.3);
				double[] tip = spine(u - 0.4 * len, rc + len);
				bone(top, tip, 0.95, 0.5);
			}
			// Wings out each side.
			if (u > -50) for (int side = -1; side <= 1; side += 2) {
				double w = rc + (u < -22 ? 1.2 : 2.6);
				bone(spine(u, 0), at(u - 0.6, spineV(u) + side * w, spineH(u) - 0.4), 0.8, 0.5);
			}
		}
	}

	private void ribs() {
		int pairs = 9;
		for (int i = 0; i < pairs; i++) {
			double u = -12 + i * 4 + random.nextDouble() * 0.6;
			double bulge = Math.sin(Math.PI * (i + 0.5) / pairs);
			double r = 11 + 4 * bulge + random.nextDouble();
			double h = spineH(u);
			for (int side = -1; side <= 1; side += 2) {
				double[] p0 = at(u, side * 2.2, h - 0.4), p1 = at(u - 1.2, side * r * 1.12, h + 0.5), p2 = here(u - 2.6, side * r, -3);
				boolean broken = random.nextFloat() < 0.16f;
				double end = broken ? 0.5 + random.nextDouble() * 0.25 : 1;
				int segs = 14;
				double[] last = p0;
				for (int k = 1; k <= segs; k++) {
					double t = end * k / segs;
					double[] p = bez(p0, p1, p2, t);
					bone(last, p, Mth.lerp(t - end / segs, 1.35, 0.95), Mth.lerp(t, 1.35, 0.95));
					last = p;
				}
				if (broken) {
					// What snapped off lies in the grass beside it.
					double a = random.nextDouble() * 0.8 - 0.4;
					double[] f0 = here(u - 3 + a * 6, side * (r + 2.5), 0.3), f1 = here(u + 3 + a * 4, side * (r + 4.5 + random.nextDouble() * 2), 0.3);
					bone(f0, f1, 1.1, 0.9);
				}
			}
		}
		// A last short pair over the hips and a sternum's broken plates in the pit.
		for (int side = -1; side <= 1; side += 2) chain(1.1, 0.8, at(-16, side * 2, spineH(-16)), at(-17, side * 8, spineH(-16) - 2), here(-18, side * 9.5, 1));
	}

	private static double[] bez(double[] a, double[] b, double[] c, double t) {
		double k = 1 - t;
		return new double[] {k * k * a[0] + 2 * k * t * b[0] + t * t * c[0], k * k * a[1] + 2 * k * t * b[1] + t * t * c[1], k * k * a[2] + 2 * k * t * b[2] + t * t * c[2]};
	}

	private void hips() {
		// A bowl of bone sunk in the land, open at the top.
		int floorBowl = Integer.MIN_VALUE;
		shell(BONE, at(-18, 0, 4), 7, 9, 6, floorBowl);
		shell(AIR, at(-18, 0, 4), 5.6, 7.6, 4.8, floorBowl);
		shell(AIR, at(-18, 0, 11), 6.5, 8.5, 4, floorBowl);
		for (int side = -1; side <= 1; side += 2) {
			chain(2.6, 1.2, at(-18, side * 6, 6), at(-15, side * 9, 11), at(-13, side * 11, 15));
			chain(2.2, 1.0, at(-20, side * 7, 7), at(-23, side * 10, 12));
			chain(1.6, 1.0, at(-22, side * 4, 1), at(-26, side * 5, -2));
		}
	}

	private void limbs() {
		int raised = random.nextInt(3) - 1;   // -1, 1: that hind leg stands up in the air; 0: both lie down
		for (int side = -1; side <= 1; side += 2) {
			double[] hip = at(-18, side * 8, 5);
			if (side == raised) {
				double[] knee = at(-10, side * 13, 17), ankle = at(-17, side * 16, 25);
				chain(1.9, 1.5, hip, knee);
				chain(1.4, 1.1, knee, ankle);
				for (int c = -1; c <= 1; c++) chain(0.8, 0.3, ankle, at(-19 + c * 1.5, side * (17 + c), 29), at(-21 + c * 2, side * (17.5 + c), 30.5));
			} else {
				double[] knee = here(-8, side * 16, 1.2), ankle = here(-20, side * 21, 0.6);
				chain(1.9, 1.5, hip, knee);
				chain(1.4, 1.1, knee, ankle);
				for (int c = -1; c <= 1; c++) chain(0.8, 0.3, ankle, here(-26 + c, side * (22 + c * 2.2), 0.8), here(-28.5 + c, side * (22.5 + c * 2.6), -0.3));
			}
			// The forelimb lies forward, its claws hooked into the ground.
			double[] shoulder = at(20, side * 7, 9), elbow = here(26, side * 15, 1.2), wrist = here(34, side * 16, 0.8);
			chain(1.7, 1.4, shoulder, elbow);
			chain(1.3, 1.1, elbow, wrist);
			for (int f = 0; f < 4; f++) {
				double v = side * (13.5 + f * 1.8);
				chain(0.95, 0.25, wrist, here(39, v, 1.4), here(42.5, v + side * 0.4, 0.4), here(43.5, v + side * 0.5, -0.6));
			}
			// Shoulder blade.
			chain(2.0, 1.0, at(17, side * 6, 13), at(14, side * 9, 7));
		}
	}

	private void skull() {
		int g = (int) Math.floor(at(47, 0, 0)[1]);
		// Cranium: a shell you can walk into, its floor level with the ground.
		shell(BONE, at(47, 0, 6), 9, 8, 7.5, Integer.MIN_VALUE);
		ops.add(new Op(AIR, SHELL, at(47, 0, 6.5), at(47, 0, 6.5), 7.2 * s, 6.2 * s, 6 * s, cos, sin, g + 1, 0));
		for (int side = -1; side <= 1; side += 2) {
			ops.add(new Op(AIR, SHELL, at(52, side * 7.2, 9), at(52, side * 7.2, 9), 2.8 * s, 2.4 * s, 2.6 * s, cos, sin, Integer.MIN_VALUE, 0));   // eye sockets
			bone(at(48.5, side * 7.6, 12.2), at(55.5, side * 7.0, 11.6), 1.5, 1.1);   // brow
			chain(1.3, 1.0, at(44, side * 7.6, 4), at(52, side * 6.4, 2.5));   // cheek
			// Horns sweep back over the neck and hook down.
			chain(2.1, 0.45, at(41, side * 5, 12), at(36, side * 8, 17), at(31, side * 10.5, 20), at(27, side * 12.5, 18.5), at(25.5, side * 13.5, 14.5));
		}
		// Snout: long, hollow, nostrils at the front.
		bone(at(53, 0, 5.5), at(68, 0, 4), 5.5, 2.7);
		air(at(53, 0, 6.2), at(66, 0, 5), 3.4, 1.2);
		for (int side = -1; side <= 1; side += 2) air(at(67.4, side * 1.3, 5.4), at(68.6, side * 1.3, 5.6), 0.9, 0.9);
		// The mouth hangs open: a way in between the teeth.
		ops.add(new Op(AIR, CAPSULE, at(71, 0, 1.6), at(48, 0, 2.6), 2.3 * s, 2.3 * s, 0, 0, 0, g + 1, 0));
		for (int side = -1; side <= 1; side += 2) {
			for (double u = 55; u <= 68.5; u += 1.8) {
				double rad = Mth.lerp((u - 53) / 15, 5.5, 2.7);
				double v = side * Math.max(1.7, rad - 1.0);
				double len = u > 64 ? 4.4 : 3.6;   // the fangs at the front are longest
				double[] root = at(u, v, 4 - rad * 0.55), tip = at(u + 0.3, v * 0.96, Math.max(0.4, 4 - rad * 0.55 - len));
				bone(root, tip, 0.62, 0.18);
			}
			// The lower jaw lies in the ground, teeth up.
			double[] back = here(42, side * 7.4, 0.4), front = here(71, side * 2.3, 0.7);
			bone(back, front, 1.7, 1.15);
			for (double u = 56; u <= 69; u += 2.2) {
				double k = (u - 42) / 29;
				double[] root = here(u, side * Mth.lerp(k, 7.4, 2.3), 1.4), tip = here(u - 0.2, side * Mth.lerp(k, 7.4, 2.3) * 0.95, 3.2);
				bone(root, tip, 0.55, 0.18);
			}
		}
		// Through the back of the skull into the neck.
		air(at(38.5, spineV(38.5), spineH(38.5)), at(43.5, 0, 3.4), 1.5, 1.5);
		for (int k = 0; k < 3; k++) point(BONE_PILE, at(44.5 - k * 0.9, 0, 1 + k));
	}

	private void inside() {
		// The spinal canal: from the skull up the neck, along the back, to the hips.
		// Its floor first: a ridge of bone under the whole run, so the gaps between the vertebrae do not drop you out.
		for (double u = 40; u > -20; u -= 2) bone(spine(u, -2.2), spine(u - 2, -2.2), 1.1, 1.1);
		double[] last = null;
		for (double u = 40; u >= -20; u -= 2) {
			double[] p = spine(u, 0);
			if (last != null) air(last, p, 1.5, 1.5);
			last = p;
		}
		// Down out of the canal into the hip bowl.
		tunnel(1.5, spine(-20, 0), at(-19, 0, 6), at(-18, 0, 1.5));
		point(LURKER, spine(4, -0.5));

		// The belly pit: the earth fell in under the ribs. Floor flat, eight deep, a ramp out at the hips.
		double[] pit = at(4, 0, -3);
		int pitFloor = (int) Math.floor(at(4, 0, -8)[1]);
		ops.add(new Op(AIR, SHELL, pit, pit, 13 * s, 8 * s, 6.5 * s, cos, sin, pitFloor, 0));
		tunnel(2.0, at(-6, 0, -7), at(-12, 4, -3), at(-15, 6.5, 1.5));

		// The vault under the hips, and its hoard.
		double[] vault = at(-18, 0, -16);
		int vaultFloor = (int) Math.floor(at(-18, 0, -19)[1]);
		ops.add(new Op(AIR, SHELL, vault, vault, 9 * s, 9 * s, 5.5 * s, cos, sin, vaultFloor, 0));
		ops.add(new Op(HOARD, SHELL, at(-18, 0, -19.2), at(-18, 0, -19.2), 4.6 * s, 4.6 * s, 2.6 * s, cos, sin, vaultFloor, 0));
		// Ramp from the hip bowl, round and down.
		tunnel(1.6, at(-18, 0, -1), at(-13, 4, -4), at(-17, 8, -7.5), at(-22.5, 5, -11), at(-21, 2, -13.5));
		// Two winding ways from the pit.
		tunnel(1.7, at(-4, -5, -6.6), at(-8, -12, -9.5), at(-14, -12, -13), at(-17, -7.5, -17.4));
		tunnel(1.7, at(-3, 5, -6.6), at(1, 12, -10), at(-9, 15, -13.5), at(-19, 8.5, -17.4));
		// Niches off them: a chest each and something waiting.
		double[][] niches = {at(-11, -15, -10.5), at(-4, 16, -11.5)};
		for (double[] c : niches) {
			int floor = (int) Math.floor(c[1] - 1.6 * s);
			ops.add(new Op(AIR, SHELL, c, c, 2.6 * s, 2.6 * s, 2.4 * s, cos, sin, floor, 0));
			point(CHEST_BELLY, new double[] {c[0], floor + 0.5, c[2]});
			point(LURKER, new double[] {c[0] + 1, floor + 0.5, c[2] + 1});
			point(WEB, new double[] {c[0] - 1, floor + 2.5, c[2]});
		}

		// What lies about: bone piles and skulls in the pit, coarse earth, webs in the tunnels.
		for (int k = 0; k < 14; k++) {
			double u = 4 + (random.nextDouble() - 0.5) * 20, v = (random.nextDouble() - 0.5) * 11;
			point(random.nextInt(3) == 0 ? SKULL : random.nextBoolean() ? BONE_PILE : COARSE, flat(at(u, v, 0), pitFloor));
		}
		for (int k = 0; k < 4; k++) point(PICKER, flat(at(4 + (random.nextDouble() - 0.5) * 16, (random.nextDouble() - 0.5) * 8, 0), pitFloor));
		for (int k = 0; k < 3; k++) {
			int side = random.nextBoolean() ? 1 : -1;
			point(PICKER, here(-4 + random.nextDouble() * 20, side * (9.5 + random.nextDouble() * 2), 1.2));
		}
		for (int k = 0; k < 6; k++) point(WEB, at(-8 - random.nextDouble() * 8, (random.nextBoolean() ? 1 : -1) * (12 + random.nextDouble() * 2), -10.5));

		// The skull: what the last ones to come here dropped, and what eats them.
		int skullFloor = (int) Math.floor(at(47, 0, 0)[1]) + 1;
		point(CHEST_SKULL, flat(at(46, -3.5, 0), skullFloor));
		point(CHEST_SKULL, flat(at(49, 3.5, 0), skullFloor));
		point(LURKER, flat(at(45, 2, 0), skullFloor));
		point(LURKER, flat(at(51, -2, 0), skullFloor));
		for (int k = 0; k < 5; k++) point(random.nextBoolean() ? SKULL : BONE_PILE, flat(at(42 + random.nextDouble() * 9, (random.nextDouble() - 0.5) * 7, 0), skullFloor));
		point(WEB, flat(at(47, 0, 0), skullFloor + (int) (9 * s)));

		// The hoard: chests half in the pile, candles that someone keeps lit, lanterns of souls, and its keeper on top.
		point(CHEST_HOARD, flat(at(-18, 5.2, 0), vaultFloor));
		point(CHEST_HOARD, flat(at(-13.2, -1.5, 0), vaultFloor));
		point(CHEST_HOARD, flat(at(-22.5, -3, 0), vaultFloor));
		for (int k = 0; k < 9; k++) {
			double a = k * Math.PI * 2 / 9 + random.nextDouble() * 0.3, r = 6 + random.nextDouble() * 1.5;
			point(k % 3 == 0 ? SKULL : CANDLE, flat(at(-18 + Math.cos(a) * r, Math.sin(a) * r, 0), vaultFloor));
		}
		point(SOUL_LANTERN, flat(at(-24.5, 4, 0), vaultFloor));
		point(SOUL_LANTERN, flat(at(-11.5, -4, 0), vaultFloor));
		point(HOARDER, at(-18, 0, -16.2));
	}

	private static double[] flat(double[] p, int y) {
		return new double[] {p[0], y + 0.5, p[2]};
	}

	/** Everything the skeleton covers. */
	BoundingBox box() {
		int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
		for (Op o : ops) {
			x0 = Math.min(x0, o.x0);
			y0 = Math.min(y0, o.y0);
			z0 = Math.min(z0, o.z0);
			x1 = Math.max(x1, o.x1);
			y1 = Math.max(y1, o.y1);
			z1 = Math.max(z1, o.z1);
		}
		return new BoundingBox(x0, y0, z0, x1, y1, z1);
	}

	/** A steady number from 0 to 1 for a block, the same whichever chunk asks. */
	static double hash(long seed, int x, int y, int z) {
		long h = seed ^ x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
		h = (h ^ h >>> 31) * 0xBF58476D1CE4E5B9L;
		h = (h ^ h >>> 29) * 0x94D049BB133111EBL;
		return ((h ^ h >>> 32) >>> 11) / (double) (1L << 53);
	}

	static EntityType<?> mob(int what) {
		return what == PICKER ? BoneMobs.PICKER : what == LURKER ? BoneMobs.LURKER : BoneMobs.HOARDER;
	}
}
