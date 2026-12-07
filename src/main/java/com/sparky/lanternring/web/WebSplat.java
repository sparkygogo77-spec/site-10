package com.sparky.lanternring.web;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/**
 * WEB5: a glob that hits a block splats flat on the face it hit, a small web laid on the block for the glob's life:
 * spokes out from where it struck, joined by two rings of strand sagging a little toward the middle. Pure maths
 * (WebGrabClient draws it, the server tests check it lies on the face).
 */
public final class WebSplat {
	/** Spokes round the splat; how far off the face the strands are laid, blocks. */
	public static final int SPOKES = 8;
	public static final double LIFT = 0.03;
	/** The rings, as shares of the splat's size. */
	private static final double[] RINGS = {0.45, 0.8};

	private WebSplat() {
	}

	/**
	 * The face a glob flying along {@code dir} struck at {@code hit}: of the axes on which the point sits on a block's
	 * edge, the one it was flying along most; its side faces back toward where it came from.
	 */
	public static Direction face(Vec3 hit, Vec3 dir) {
		double[] p = {hit.x, hit.y, hit.z}, d = {dir.x, dir.y, dir.z};
		int best = -1;
		for (int k = 0; k < 3; k++) {
			double off = Math.abs(p[k] - Math.round(p[k]));
			if (off > 0.02) continue;
			if (best < 0 || Math.abs(d[k]) > Math.abs(d[best])) best = k;
		}
		// Not on an edge (a hit inside a slab or a plant): the axis it flew along most.
		if (best < 0) {
			best = 0;
			for (int k = 1; k < 3; k++) if (Math.abs(d[k]) > Math.abs(d[best])) best = k;
		}
		Direction.Axis axis = best == 0 ? Direction.Axis.X : best == 1 ? Direction.Axis.Y : Direction.Axis.Z;
		return Direction.fromAxisAndDirection(axis, d[best] > 0 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE);
	}

	/**
	 * The splat's strands, each a short path of points on {@code face} round {@code hit}, {@code size} blocks across at
	 * most from the middle; {@code seed} varies the spokes' lengths so no two look alike.
	 */
	public static List<Vec3[]> strands(Vec3 hit, Direction face, double size, long seed) {
		Vec3 n = new Vec3(face.getStepX(), face.getStepY(), face.getStepZ());
		Vec3 u = face.getAxis() == Direction.Axis.Y ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
		Vec3 v = n.cross(u);
		Vec3 c = hit.add(n.scale(LIFT));
		double[] len = new double[SPOKES], turn = new double[SPOKES];
		long s = seed * 0x9E3779B97F4A7C15L + 1;
		for (int i = 0; i < SPOKES; i++) {
			s = s * 6364136223846793005L + 1442695040888963407L;
			double r1 = ((s >>> 11) & 0xFFFF) / 65535.0;
			s = s * 6364136223846793005L + 1442695040888963407L;
			double r2 = ((s >>> 11) & 0xFFFF) / 65535.0;
			len[i] = size * (0.75 + 0.25 * r1);
			turn[i] = (i + 0.3 * (r2 - 0.5)) * Math.PI * 2 / SPOKES;
		}
		List<Vec3[]> out = new ArrayList<>();
		for (int i = 0; i < SPOKES; i++) {
			Vec3 dirI = u.scale(Math.cos(turn[i])).add(v.scale(Math.sin(turn[i])));
			out.add(new Vec3[] {c, c.add(dirI.scale(len[i] * 0.5)), c.add(dirI.scale(len[i]))});
		}
		for (double ring : RINGS) {
			for (int i = 0; i < SPOKES; i++) {
				int j = (i + 1) % SPOKES;
				Vec3 a = c.add(u.scale(Math.cos(turn[i])).add(v.scale(Math.sin(turn[i]))).scale(len[i] * ring));
				Vec3 b = c.add(u.scale(Math.cos(turn[j])).add(v.scale(Math.sin(turn[j]))).scale(len[j] * ring));
				// Each span sags a little toward the middle, as a web's rings do.
				Vec3 mid = a.add(b).scale(0.5);
				mid = mid.add(c.subtract(mid).scale(0.18));
				out.add(new Vec3[] {a, mid, b});
			}
		}
		return out;
	}
}
