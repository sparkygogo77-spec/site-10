package com.sparky.lanternring;

import com.sparky.lanternring.web.RopeSim;
import net.minecraft.world.phys.Vec3;

/**
 * 🪢 ROPELASSO (J, 6 Dec: the web line "looks stiff like the lanterns lasso which it shouldnt it should be like a real
 * rope and tick according to the game so its accurate"). The lantern's lasso string as a real rope: WEB4's
 * {@link RopeSim} (one rope, two looks: the web's thread and the lantern's tube of light), stepped on the game's 20
 * ticks from the ring to the bubble's near side.
 * <p>
 * Its length comes from the server's hold distance (sent in every lasso message), so every player's client runs the
 * same rope from the same ends. A catch at rest hangs with {@link #SLACK} and sways; dragged fast it is under load and
 * pulls straight (the faster, the straighter, all the way at {@link #LOAD_FULL}), and when the ring end moves faster
 * than the bubble the rope whips after it. The states and their moves:
 * <ul>
 * <li>cast (enter): the rope flies out of the ring to the bubble over {@link #CAST_TICKS};</li>
 * <li>held: hangs, sways, pulls straight under load; going taut from slack is a twang (the tube flares
 * {@link #TWANG_TICKS});</li>
 * <li>thrown (leave): the far end flies on with the bubble until the rope runs out, lets go and whips back into the
 * ring;</li>
 * <li>released (leave): the rope winds back into the ring from the bubble's side, sagging as it comes.</li>
 * </ul>
 * Pure maths: the client draws it, the server tests check it.
 */
public final class LassoRope {
	/** Ticks the rope takes to fly out of the ring to a new catch. */
	public static final int CAST_TICKS = 6;
	/** A still catch's rope is this much longer than ring-to-bubble at its hold distance, so it hangs. */
	public static final double SLACK = 1.06;
	public static final double MIN_LENGTH = 0.3;
	/** Bubble speed (blocks a tick) from which the rope is under load, and at which it is pulled fully straight. */
	public static final double LOAD_FROM = 0.08, LOAD_FULL = 0.5;
	/** Taut from this share of its length apart, slack again under the second (no flicker at the edge). */
	public static final double TAUT_AT = 0.985, SLACK_AT = 0.95;
	/** Ticks the tube flares when the rope snaps taut. */
	public static final int TWANG_TICKS = 8;
	/** A let-go bubble moving at least this fast (blocks a tick) was thrown, slower it was set down. */
	public static final double THROW_SPEED = 0.2;
	/** Share of the let-go time after which the rope winds back in (matches the shell coming apart). */
	public static final double RETRACT_START = 0.45;

	/** What a tick did, for the feel and sound. */
	public enum Event { NONE, CAST, TAUT }

	private final RopeSim sim = new RopeSim();
	private int age;
	private boolean taut, released, thrown;
	private int twang;
	private double length, letGoLength;
	private Vec3 lastSurface;
	private double speed;
	/** Ring and far end this tick (the ends the rope was stepped with). */
	private Vec3 ring, tip;

	/** The rope's length for a catch held {@code hold} blocks from the eyes in a bubble of {@code radius}. */
	public static double lengthFor(double hold, double radius) {
		return Math.max(MIN_LENGTH, (hold - radius) * SLACK);
	}

	/** The point on a bubble round {@code center} nearest the ring: where the rope ties on. */
	public static Vec3 surface(Vec3 ring, Vec3 center, double radius) {
		Vec3 d = center.subtract(ring);
		double len = d.length();
		if (len <= radius + 1e-3) return ring;
		return center.subtract(d.scale(radius / len));
	}

	/**
	 * One tick held: the ring at {@code ring}, the bubble's near side at {@code surface}, the server's rope
	 * {@code restLength} ({@link #lengthFor}).
	 */
	public Event hold(Vec3 ring, Vec3 surface, double restLength) {
		boolean first = age == 0;
		age++;
		speed = lastSurface == null ? 0 : surface.distanceTo(lastSurface);
		lastSurface = surface;
		double cast = castShare(age);
		Vec3 to = ring.add(surface.subtract(ring).scale(cast));
		double chord = ring.distanceTo(surface);
		double load = clamp((speed - LOAD_FROM) / (LOAD_FULL - LOAD_FROM));
		double full = restLength + (Math.min(restLength, chord) - restLength) * load;
		length = Math.max(MIN_LENGTH * cast, full * cast);
		this.ring = ring;
		tip = to;
		sim.step(ring, to, Math.max(1e-3, length));
		if (twang > 0) twang--;
		if (first) return Event.CAST;
		double ratio = ring.distanceTo(to) / Math.max(1e-3, length);
		if (!taut && ratio >= TAUT_AT && age > CAST_TICKS) {
			taut = true;
			twang = TWANG_TICKS;
			return Event.TAUT;
		}
		if (taut && ratio < SLACK_AT) taut = false;
		return Event.NONE;
	}

	/** The bubble let go: thrown if it was moving fast. Returns whether it was thrown. */
	public boolean letGo() {
		if (!released) {
			released = true;
			thrown = speed >= THROW_SPEED;
			letGoLength = Math.max(length, ring == null ? MIN_LENGTH : ring.distanceTo(tip));
		}
		return thrown;
	}

	/**
	 * One tick after letting go, {@code t} of the way (0 to 1) through the let-go: the far end stays on the bubble
	 * (as far as the rope reaches), then the rope winds back into the ring.
	 */
	public void retract(Vec3 ring, Vec3 surface, double t) {
		letGo();
		double left = retractLeft(t);
		Vec3 d = surface.subtract(ring);
		double chord = d.length();
		Vec3 to = chord < 1e-6 ? ring : ring.add(d.scale(Math.min(chord, left) / chord));
		length = Math.max(1e-3, left);
		speed = lastSurface == null ? speed : surface.distanceTo(lastSurface);
		lastSurface = surface;
		this.ring = ring;
		tip = to;
		sim.step(ring, to, length);
		if (twang > 0) twang--;
	}

	/** How much rope is still out {@code t} of the way through the let-go. */
	public double retractLeft(double t) {
		double pull = clamp((t - RETRACT_START) / (1 - RETRACT_START));
		return letGoLength * (1 - pull * pull * (3 - 2 * pull));
	}

	/**
	 * Where the rope's far end is drawn this frame, for a ring drawn at {@code ring} and a bubble side at
	 * {@code surface} ({@code partial} between ticks; {@code t} the let-go share, ignored while held).
	 */
	public Vec3 drawnTip(Vec3 ring, Vec3 surface, float partial, double t) {
		Vec3 d = surface.subtract(ring);
		if (!released) return ring.add(d.scale(castShare(Math.max(0, age - 1 + partial))));
		double chord = d.length();
		double left = retractLeft(t);
		return chord < 1e-6 ? ring : ring.add(d.scale(Math.min(chord, left) / chord));
	}

	/** The rope to draw between ticks with its ends at this frame's {@code ring} and {@code tip}. */
	public Vec3[] path(Vec3 ring, Vec3 tip, float partial) {
		return sim.path(ring, tip, partial);
	}

	/** How much the tube flares now (0 to 1): just after a twang. */
	public float flare(float partial) {
		return (float) clamp((twang - partial) / TWANG_TICKS);
	}

	public boolean started() {
		return sim.started();
	}

	public boolean taut() {
		return taut;
	}

	public boolean thrown() {
		return thrown;
	}

	/** The rope's length now (blocks), the drawn rope's pieces end to end, and the bubble's speed (tests). */
	public double length() {
		return length;
	}

	public double drawnLength() {
		return sim.drawnLength();
	}

	public double sag() {
		return sim.sag();
	}

	public double energy() {
		return sim.energy();
	}

	public double speed() {
		return speed;
	}

	private static double castShare(double age) {
		double f = clamp(age / CAST_TICKS);
		// Flies out fast and eases onto the bubble.
		return 1 - (1 - f) * (1 - f) * (1 - f);
	}

	private static double clamp(double v) {
		return v < 0 ? 0 : v > 1 ? 1 : v;
	}
}
