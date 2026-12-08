package com.sparky.lanternring.test;

import com.sparky.lanternring.arena.FossilCanyon;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/**
 * ARENA2: the Fossil canyon with no game (pure checks, shared by {@link ArenaUnitTest} and {@link ArenaServerTest}).
 * Returns what failed; empty means green.
 */
public final class ArenaChecks {
	static final long SEED = 20261208L;
	static final int[] SITE = {1234, -567};
	/** Flat land at y 80 for the tunnel and the light shafts. */
	static final IntBinaryOperator FLAT = (x, z) -> 80;

	private ArenaChecks() {
	}

	/** A fingerprint of the whole canyon: every block's kind on a 2-block grid over its square. */
	static long fingerprint(FossilCanyon a) {
		long h = 1469598103934665603L;
		int r = FossilCanyon.REACH;
		for (int x = a.cx - r; x <= a.cx + r; x += 2) {
			for (int z = a.cz - r; z <= a.cz + r; z += 2) {
				if (!a.columnNear(x, z)) continue;
				for (int y = a.minY(); y <= 84; y += 2) h = (h ^ (a.kind(x, y, z, FLAT) + 31L * y)) * 1099511628211L;
			}
		}
		return h;
	}

	/** The highest air straight over a floor spot (the roof's underside), or the spot's y if none. */
	static int roofOver(FossilCanyon a, int x, int y, int z) {
		int top = y;
		for (int yy = y; yy < 80 && a.kind(x, yy, z, FLAT) != FossilCanyon.LEAVE; yy++) top = yy;
		return top + 1;
	}

	static List<String> run(double ropeRange) {
		List<String> fail = new ArrayList<>();
		long one = fingerprint(new FossilCanyon(SEED, SITE[0], SITE[1]));
		long two = fingerprint(new FossilCanyon(SEED, SITE[0], SITE[1]));
		if (one != two) fail.add("two runs from one seed carved differently");
		long other = fingerprint(new FossilCanyon(SEED + 1, SITE[0], SITE[1]));
		if (other == one) fail.add("another seed carved the same canyon");

		FossilCanyon a = new FossilCanyon(SEED, SITE[0], SITE[1]);
		int spots = 0, farRibs = 0;
		double worst = 0;
		String worstAt = "";
		for (int u = -FossilCanyon.HALF_LEN + 8; u <= FossilCanyon.HALF_LEN - 8; u += 4) {
			for (double fv = -0.8; fv <= 0.81; fv += 0.4) {
				double[] p = a.floorAt(u, fv);
				int x = (int) Math.floor(p[0]), y = (int) Math.floor(p[1]), z = (int) Math.floor(p[2]);
				if (a.kind(x, y, z, FLAT) != FossilCanyon.AIR) continue;   // a rib leg or the skull stands here
				spots++;
				double best = roofOver(a, x, y, z) - y;
				double bestBone = Double.MAX_VALUE;
				for (double[] q : a.anchors()) bestBone = Math.min(bestBone, Math.sqrt(sq(q[0] - x) + sq(q[1] - y) + sq(q[2] - z)));
				best = Math.min(best, bestBone);
				if (best > worst) {
					worst = best;
					worstAt = "u " + u + " fv " + fv;
				}
				if (Math.abs(u) <= 40 && bestBone > ropeRange) farRibs++;
			}
		}
		if (spots < 150) fail.add("too few open floor spots: " + spots);
		if (worst > ropeRange) fail.add("a floor spot has no anchor within the rope's " + ropeRange + ": " + worst + " at " + worstAt);
		if (farRibs > 0) fail.add(farRibs + " floor spots in the middle have no bone within the rope's reach");

		// The rex: at the low end, on open floor, far from the skull, and the way in too narrow to follow far.
		int[] rex = a.rexSpawn(), skull = a.skullInside();
		if (a.kind(rex[0], rex[1], rex[2], FLAT) != FossilCanyon.AIR || a.kind(rex[0], rex[1] + 6, rex[2], FLAT) != FossilCanyon.AIR)
			fail.add("the rex's spot is not open: " + rex[0] + " " + rex[1] + " " + rex[2]);
		if (a.kind(rex[0], rex[1] - 1, rex[2], FLAT) == FossilCanyon.AIR) fail.add("the rex's spot has no floor");
		if (Math.hypot(rex[0] - skull[0], rex[2] - skull[2]) < 150) fail.add("the rex starts too near the way in");
		if (a.kind(skull[0], skull[1], skull[2], FLAT) != FossilCanyon.AIR) fail.add("inside the skull is not open");

		// The way in reaches the land: some tunnel column is open at the surface (y 80).
		boolean opens = false;
		for (int s = 0; s <= FossilCanyon.TUNNEL_LEN && !opens; s++) {
			double[] t = a.tunnelAt(s);
			opens = a.kind((int) Math.floor(t[0]), 80, (int) Math.floor(t[2]), FLAT) == FossilCanyon.AIR;
		}
		if (!opens) fail.add("the tunnel never comes out at the surface");
		// ... and is walkable all the way: open 2 blocks over its ramp along the whole length up to the surface.
		for (int s = -8; s <= FossilCanyon.TUNNEL_LEN; s += 3) {
			double[] t = a.tunnelAt(s);
			if (t[1] + 3 >= 80) break;
			int x = (int) Math.floor(t[0]), y = (int) Math.ceil(t[1]) + 1, z = (int) Math.floor(t[2]);
			if (a.kind(x, y, z, FLAT) != FossilCanyon.AIR || a.kind(x, y + 1, z, FLAT) != FossilCanyon.AIR) {
				fail.add("the tunnel is blocked " + s + " blocks back from the skull at " + x + " " + y + " " + z);
				break;
			}
		}
		return fail;
	}

	private static double sq(double v) {
		return v * v;
	}
}
