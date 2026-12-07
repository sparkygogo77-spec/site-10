package com.sparky.lanternring.web;

import net.minecraft.world.phys.Vec3;

/**
 * WEB4 line 9, the real rope (J, 6 Dec: "proper tight web rope physics when swinging things around because it looks
 * stiff like the lanterns lasso which it shouldnt it should be like a real rope and tick according to the game so its
 * accurate").
 * <p>
 * A verlet rope of {@link #SEGMENTS} pieces pinned at both ends, stepped once per game tick (20 a second) with the
 * game's own fall ({@link #GRAVITY} down, {@link #AIR} of the speed kept a tick). Each piece is held to its share of
 * the rope's length, so a slack rope sags and swings and a rope whose ends move fast whips; once the ends are as far
 * apart as the rope is long it is pulled straight (taut under load). Damping means a rope left alone only ever loses
 * energy. Between ticks the points are drawn where they were a tick ago lerped to where they are now, so it moves at
 * the game's pace and looks smooth. Pure maths: the client draws it, the server tests check it.
 */
public final class RopeSim {
	/** Pieces of rope. */
	public static final int SEGMENTS = 16;
	/** The game's fall for a loose thing, blocks/tick², and the share of speed kept each tick (the game keeps 0.98). */
	public static final double GRAVITY = 0.08, AIR = 0.96;
	/** Each tick is worked in this many small steps, with this many constraint passes each. */
	public static final int SUBSTEPS = 4, ITERATIONS = 12;
	/** From this share of its length apart the rope is drawn more and more straight, fully straight at its length. */
	public static final double TAUT_FROM = 0.97;

	private final int n;
	/** Now, a tick ago (verlet's speed) and at the start of this tick (drawing between ticks). */
	private final double[] x, y, z, px, py, pz, ox, oy, oz;
	private double length;
	private boolean started;
	/** WEB5: end a let go (a dropped line hanging from its anchor, {@link #hang}). */
	private boolean loose;

	public RopeSim() {
		this(SEGMENTS);
	}

	public RopeSim(int segments) {
		n = Math.max(2, segments);
		x = new double[n + 1];
		y = new double[n + 1];
		z = new double[n + 1];
		px = new double[n + 1];
		py = new double[n + 1];
		pz = new double[n + 1];
		ox = new double[n + 1];
		oy = new double[n + 1];
		oz = new double[n + 1];
	}

	public int segments() {
		return n;
	}

	public boolean started() {
		return started;
	}

	/** The rope's own length, blocks. */
	public double restLength() {
		return length;
	}

	/** One game tick: ends pinned at {@code a} and {@code b}, the rope {@code ropeLength} long. */
	public void step(Vec3 a, Vec3 b, double ropeLength) {
		loose = false;
		length = Math.max(1e-3, ropeLength);
		if (!started) {
			// Laid out from end to end, a slack rope as a V hanging from its middle (already its full length, so it
			// starts with no speed and only falls from there into its sag).
			double chord = Math.sqrt(sq(b.x - a.x) + sq(b.y - a.y) + sq(b.z - a.z));
			double depth = length > chord ? Math.sqrt(sq(length / 2) - sq(chord / 2)) : 0;
			for (int i = 0; i <= n; i++) {
				double f = i / (double) n;
				double drop = depth * (1 - Math.abs(2 * f - 1));
				x[i] = px[i] = ox[i] = a.x + (b.x - a.x) * f;
				y[i] = py[i] = oy[i] = a.y + (b.y - a.y) * f - drop;
				z[i] = pz[i] = oz[i] = a.z + (b.z - a.z) * f;
			}
			started = true;
		}
		System.arraycopy(x, 0, ox, 0, n + 1);
		System.arraycopy(y, 0, oy, 0, n + 1);
		System.arraycopy(z, 0, oz, 0, n + 1);
		for (int sub = 0; sub < SUBSTEPS; sub++) substep(a, b, sub);
		// Under load: pulled straight. The share straightened is taken off the remembered speed too, so it never
		// springs back with energy it did not have.
		double chord = Math.sqrt(sq(b.x - a.x) + sq(b.y - a.y) + sq(b.z - a.z));
		double t = clamp((chord / length - TAUT_FROM) / (1 - TAUT_FROM));
		if (t > 0) {
			for (int i = 1; i < n; i++) {
				double f = i / (double) n;
				double sx = a.x + (b.x - a.x) * f, sy = a.y + (b.y - a.y) * f, sz = a.z + (b.z - a.z) * f;
				double mx = (sx - x[i]) * t, my = (sy - y[i]) * t, mz = (sz - z[i]) * t;
				x[i] += mx;
				y[i] += my;
				z[i] += mz;
				px[i] += mx;
				py[i] += my;
				pz[i] += mz;
			}
		}
	}

	/**
	 * WEB5: one game tick of a dropped line, end b still stuck at {@code anchor} and end a let go: the whole rope,
	 * the free end too, falls and swings from the anchor at its own length, losing energy as before.
	 */
	public void hang(Vec3 anchor) {
		if (!started) return;
		loose = true;
		System.arraycopy(x, 0, ox, 0, n + 1);
		System.arraycopy(y, 0, oy, 0, n + 1);
		System.arraycopy(z, 0, oz, 0, n + 1);
		for (int sub = 0; sub < SUBSTEPS; sub++) substep(null, anchor, sub);
	}

	/** Whether end a hangs free (a dropped line). */
	public boolean loose() {
		return loose;
	}

	/** The rope's points between the last tick and this one, as they are (a dropped line drawn where it hangs). */
	public Vec3[] points(double partial) {
		Vec3[] out = new Vec3[n + 1];
		for (int i = 0; i <= n; i++) out[i] = point(i, partial);
		return out;
	}

	/** One small step: verlet (the last move kept, damped, and the fall), then each piece held to its length. */
	private void substep(Vec3 a, Vec3 b, int sub) {
		double keep = Math.pow(AIR, 1.0 / SUBSTEPS), fall = GRAVITY / (SUBSTEPS * SUBSTEPS);
		for (int i = loose ? 0 : 1; i < n; i++) {
			double vx = (x[i] - px[i]) * keep, vy = (y[i] - py[i]) * keep, vz = (z[i] - pz[i]) * keep;
			px[i] = x[i];
			py[i] = y[i];
			pz[i] = z[i];
			x[i] += vx;
			y[i] += vy - fall;
			z[i] += vz;
		}
		// The ends go to where they are this tick in even steps.
		if (!loose) pin(0, lerpEnd(0, a, sub));
		pin(n, lerpEnd(n, b, sub));
		double rest = length / n;
		for (int k = 0; k < ITERATIONS; k++) {
			for (int i = 0; i < n; i++) {
				double dx = x[i + 1] - x[i], dy = y[i + 1] - y[i], dz = z[i + 1] - z[i];
				double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
				if (d < 1e-9) continue;
				double diff = (d - rest) / d;
				// Pinned ends do not move: their neighbour takes the whole correction.
				boolean pinA = i == 0 && !loose;
				double wa = pinA ? 0 : i + 1 == n ? 1 : 0.5, wb = i + 1 == n ? 0 : pinA ? 1 : 0.5;
				x[i] += dx * diff * wa;
				y[i] += dy * diff * wa;
				z[i] += dz * diff * wa;
				x[i + 1] -= dx * diff * wb;
				y[i + 1] -= dy * diff * wb;
				z[i + 1] -= dz * diff * wb;
			}
		}
	}

	/** End {@code i}'s place after this small step: from where it was at the tick's start toward {@code to}. */
	private Vec3 lerpEnd(int i, Vec3 to, int sub) {
		double f = (sub + 1) / (double) SUBSTEPS;
		return new Vec3(ox[i] + (to.x - ox[i]) * f, oy[i] + (to.y - oy[i]) * f, oz[i] + (to.z - oz[i]) * f);
	}

	private void pin(int i, Vec3 p) {
		x[i] = px[i] = p.x;
		y[i] = py[i] = p.y;
		z[i] = pz[i] = p.z;
	}

	/** Point {@code i} (0 = end a, {@link #segments()} = end b) between the last tick and this one. */
	public Vec3 point(int i, double partial) {
		double f = clamp(partial);
		return new Vec3(ox[i] + (x[i] - ox[i]) * f, oy[i] + (y[i] - oy[i]) * f, oz[i] + (z[i] - oz[i]) * f);
	}

	/**
	 * The rope to draw between ticks, its ends moved to where the hand and the far end are drawn this frame
	 * ({@code a}, {@code b}); the inside points follow, each by its share of the way along.
	 */
	public Vec3[] path(Vec3 a, Vec3 b, double partial) {
		Vec3[] out = new Vec3[n + 1];
		Vec3 da = a.subtract(point(0, partial)), db = b.subtract(point(n, partial));
		for (int i = 0; i <= n; i++) {
			double f = i / (double) n;
			out[i] = point(i, partial).add(da.scale(1 - f)).add(db.scale(f));
		}
		return out;
	}

	/** The rope's drawn length now, blocks (its pieces end to end). */
	public double drawnLength() {
		double t = 0;
		for (int i = 0; i < n; i++) t += Math.sqrt(sq(x[i + 1] - x[i]) + sq(y[i + 1] - y[i]) + sq(z[i + 1] - z[i]));
		return t;
	}

	/** How far the rope hangs below the straight line between its ends at most, blocks. */
	public double sag() {
		double best = 0;
		for (int i = 1; i < n; i++) {
			double f = i / (double) n;
			double sy = y[0] + (y[n] - y[0]) * f;
			best = Math.max(best, sy - y[i]);
		}
		return best;
	}

	/** Moving plus height energy of the inside points (unit mass each), for tests: never grows with the ends still. */
	public double energy() {
		double e = 0;
		// Speed per tick is the last small step's move times the steps a tick.
		double k = SUBSTEPS * SUBSTEPS;
		for (int i = 1; i < n; i++) e += 0.5 * k * (sq(x[i] - px[i]) + sq(y[i] - py[i]) + sq(z[i] - pz[i])) + GRAVITY * y[i];
		return e;
	}

	private static double sq(double v) {
		return v * v;
	}

	private static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}
}
