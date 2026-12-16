package com.sparky.lanternring.client.moon;

import com.sparky.lanternring.moon.MoonPath;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * What the sky holds at one moment of a trip, or standing on the moon: where both globes are and how big, which way
 * the sun is, how the star field has turned. Filled from the trip's progress alone; steering never changes it.
 */
final class SpaceView {
	/** One globe. */
	static final class Globe {
		boolean moon;
		final Vector3f dir = new Vector3f(0, -1, 0);
		/** Its map's +x direction as seen from here. */
		final Vector3f east = new Vector3f(1, 0, 0);
		/** Height above it in its own radii; haze over it; how solid it is drawn. */
		float altitude, haze, alpha;

		double radius() {
			return moon ? MoonPath.MOON_RADIUS : MoonPath.EARTH_RADIUS;
		}
	}

	/** Where the earth hangs in the moon's sky: to the north, fairly high, clear of the sun's path. */
	static final Vector3f EARTH_HANGS = new Vector3f(0.12f, 0.62f, -0.78f).normalize();
	/** Where it hangs from where he stands now: lower the further south he goes, under the horizon on the far side. */
	private final Vector3f hangs = new Vector3f(EARTH_HANGS);

	/** The earth as seen from {@code z}: sets at MoonPlaces.FAR_SIDE, stands overhead as far to the north. */
	static Vector3f earthFrom(double z) {
		double up = Math.asin(EARTH_HANGS.y) * (1 - z / com.sparky.lanternring.moon.life.MoonPlaces.FAR_SIDE);
		up = Math.max(-1.45, Math.min(1.5, up));
		double flat = Math.cos(up) / Math.hypot(EARTH_HANGS.x, EARTH_HANGS.z);
		return new Vector3f((float) (EARTH_HANGS.x * flat), (float) Math.sin(up), (float) (EARTH_HANGS.z * flat)).normalize();
	}
	private static final Vector3f DOWN = new Vector3f(0, -1, 0);
	/** 🌙 MOONFLIGHT2 (J 15 Dec: "the flip and all of it takes way too long"): the sky tips over in this part of the trip (was 0.66 to 0.865). */
	static final double FLIP_IN = 0.70, FLIP_OUT = 0.835;

	/**
	 * Height above the earth, in its radii, that makes it {@link MoonSettings#EARTH} degrees across. J (15 Dec): "i want to
	 * be able to see a huge earth like im talking so big". 34 degrees by default (the old one was 5.5).
	 */
	static double earthAltitude() {
		return 1 / Math.sin(Math.toRadians(com.sparky.lanternring.moon.MoonSettings.EARTH.get() / 2)) - 1;
	}

	boolean on;
	final Globe left = new Globe(), ahead = new Globe();
	final Vector3f sun = new Vector3f(0, 1, 0);
	/** Turns the star field: the whole sky tips as he goes over. */
	final Quaternionf stars = new Quaternionf(), starsBefore = new Quaternionf();
	/** How far space has replaced the sky, how bright the stars are, how bright the sun. */
	float space, starlight, sunlight;

	/** The way between two directions, a share {@code k} of the turn. */
	static Vector3f turn(Vector3f a, Vector3f b, double k, Vector3f side) {
		float dot = a.dot(b);
		if (dot < -0.9995f) {   // straight over: go by way of the side
			return k < 0.5 ? turn(a, side, k * 2, side) : turn(side, b, k * 2 - 1, side);
		}
		return new Quaternionf().slerp(new Quaternionf().rotationTo(a, b), (float) k).transform(new Vector3f(a)).normalize();
	}

	/**
	 * The trip at {@code p}.
	 *
	 * @param leftSun the sun where he set off, kept from the last moment there
	 * @param hereSun the sun of the world he is in now
	 */
	void trip(boolean out, double p, int ticks, double ground, float yaw, double shrink, Vector3f leftSun, Vector3f hereSun, boolean crossed,
			boolean leftMap, boolean aheadMap) {
		on = true;
		left.moon = !out;
		ahead.moon = out;
		float rad = (float) Math.toRadians(yaw);
		// Out: whichever way he faced is forward. Home: the earth hanging over the moon is.
		Vector3f forward = out ? new Vector3f((float) -Math.sin(rad), 0, (float) Math.cos(rad))
				: new Vector3f(EARTH_HANGS.x, 0, EARTH_HANGS.z).normalize();
		Vector3f back = new Vector3f(forward).negate();
		Vector3f first = out ? new Vector3f(forward).mul(0.5f).add(0, 0.87f, 0).normalize() : new Vector3f(hangs);
		Vector3f level = new Vector3f(forward).mul(0.995f).add(0, 0.1f, 0).normalize();

		// The globe ahead: high up, then dead ahead through the void, then under his feet.
		Vector3f a = p < 0.6 ? turn(first, level, MoonPath.smooth(0.17, 0.46, p), level) : turn(level, DOWN, MoonPath.smooth(FLIP_IN, FLIP_OUT, p), forward);
		ahead.dir.set(a);
		// The one behind: under him, then at his back, then up in the other sky.
		Vector3f rest = out ? EARTH_HANGS : new Vector3f(back).mul(0.6f).add(0, 0.8f, 0).normalize();
		Vector3f l = p < 0.6 ? turn(DOWN, back, MoonPath.smooth(0.13, 0.46, p), back) : turn(back, rest, MoonPath.smooth(FLIP_IN - 0.02, FLIP_OUT, p), new Vector3f(0, 1, 0));
		left.dir.set(l);
		for (Globe g : new Globe[] {left, ahead}) east(g, forward);

		left.altitude = (float) (MoonPath.leftAltitude(p, ticks, ground, left.radius(), shrink) / left.radius());
		// Out: the earth behind grows back to the size it has in the moon's sky, so landing and standing match.
		if (out) left.altitude = (float) Math.exp(Math.log(left.altitude) + (Math.log(earthAltitude()) - Math.log(left.altitude)) * MoonPath.smooth(0.6, 0.95, p));
		ahead.altitude = (float) (Math.max(1.6, MoonPath.aheadAltitude(p, ticks, ahead.radius(), shrink)) / ahead.radius());
		// Some haze always lies between him and the land he climbs away from.
		double hl = MoonPath.hazeLeft(p), ha = MoonPath.hazeAhead(p);
		if (!left.moon && p < MoonPath.HAZE_IN) hl = Math.max(hl, 0.25);
		left.haze = (float) (leftMap ? hl : Math.max(hl, 1 - MoonPath.smooth(0.2, 0.3, p)));
		ahead.haze = (float) (aheadMap ? ha : Math.max(ha, MoonPath.smooth(0.7, 0.78, p)));
		if (left.moon) left.haze = (float) MoonPath.glareOnly(left.haze);
		if (ahead.moon && aheadMap) ahead.haze = (float) MoonPath.glareOnly(ahead.haze);
		left.alpha = left.moon ? 1 : (float) MoonPath.smooth(0, 0.02, p);
		space = (float) MoonPath.space(p, out, !out);
		ahead.alpha = ahead.moon ? space * space : (float) (1 - MoonPath.smooth(0.94, 0.99, p));
		if (!out && p > 0.6) left.alpha = space * space;
		starlight = space * space;
		sunlight = out ? (float) MoonPath.smooth(0.05, 0.16, p) : (float) (1 - MoonPath.smooth(0.82, 0.92, p));

		Quaternionf roll = new Quaternionf().rotationTo(first, p < 0.6 ? a : level);
		if (p >= 0.6) roll.premul(new Quaternionf().rotationTo(level, a));
		roll.mul(starsBefore, stars);

		// The sun turns with the sky and settles where the other world has it.
		Vector3f s = roll.transform(new Vector3f(leftSun));
		// In the void it stands off to one side, so the moon ahead and the earth behind are both lit, half in shadow.
		Vector3f beside = new Vector3f(forward).cross(0, 1, 0).mul(0.9f).add(0, 0.34f, 0).add(new Vector3f(back).mul(0.4f)).normalize();
		s = turn(s, beside, MoonPath.smooth(0.12, 0.4, p), new Vector3f(0, 1, 0));
		if (crossed) s = turn(s, hereSun, MoonPath.smooth(FLIP_IN - 0.02, FLIP_OUT, p), forward);
		sun.set(s);
	}

	/** Standing on the moon: the ground goes on to the edge, the earth hangs still, the stars keep their last turn. */
	void standing(double height, double z, Vector3f hereSun) {
		hangs.set(earthFrom(z));
		on = true;
		left.moon = false;
		left.dir.set(hangs);
		left.altitude = (float) earthAltitude();
		left.haze = 0;
		left.alpha = 1;
		east(left, new Vector3f(EARTH_HANGS.x, 0, EARTH_HANGS.z).normalize());
		ahead.moon = true;
		ahead.dir.set(DOWN);
		ahead.east.set(1, 0, 0);
		ahead.altitude = (float) (Math.max(1.6, height) / MoonPath.MOON_RADIUS);
		ahead.haze = 0;
		ahead.alpha = 1;
		space = starlight = sunlight = 1;
		sun.set(hereSun);
	}

	/** A trip begins: from the moon its star field goes on turning from where it stood. */
	void setOff(boolean out) {
		if (out) starsBefore.identity();
		else starsBefore.set(stars);
	}

	void off() {
		on = false;
		space = 0;
	}

	private static void east(Globe g, Vector3f forward) {
		// Roll the ball from under his feet to where it is now, by way of forward and back.
		Vector3f axis = new Vector3f(0, 1, 0).cross(forward).normalize();
		Quaternionf roll = g.dir.y > -0.99999f ? new Quaternionf().rotationTo(DOWN, safe(g.dir, axis)) : new Quaternionf();
		roll.transform(g.east.set(1, 0, 0));
		// Keep it square to the line of sight.
		g.east.sub(new Vector3f(g.dir).mul(g.east.dot(g.dir))).normalize();
	}

	/** rotationTo has no one answer straight overhead: lean a hair off it. */
	private static Vector3f safe(Vector3f d, Vector3f axis) {
		return d.y > 0.9999f ? new Vector3f(d).add(new Vector3f(axis).mul(0.02f)).normalize() : d;
	}
}
