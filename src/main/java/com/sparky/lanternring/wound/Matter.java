package com.sparky.lanternring.wound;

import org.joml.Vector3f;

/**
 * 🧲 MODMERGE: what a body is made of inside, place by place, so what flies out is what was there (J, 13 Dec: "actual matter
 * inside depending where i shot"). A head is 8 x 8 x 8 little blocks: skull round a brain, eyes, teeth, the neck bone. A trunk has
 * ribs, lungs, a heart and guts; a limb a bone in its meat. Places run 0..1 in the part's box: x from the body's own left,
 * y up, z from the face to the back. Plain maths, used by both sides.
 */
public enum Matter {
	BONE, TEETH, EYE, BRAIN, MEAT, LUNG, HEART, GUT;

	public static final Matter[] ALL = values();
	/** Little blocks one round may throw, whatever the gun: the game must keep running. */
	public static final int MOST = 28;
	private static final int STEPS = 24;

	/** The little block at this place of the 8 x 8 x 8 head. */
	public static Matter head(int x, int y, int z) {
		boolean eye = y == 3 && z == 1 && (x == 1 || x == 2 || x == 5 || x == 6);
		if (eye) return EYE;
		if ((y == 1 || y == 2) && z == 1 && x >= 2 && x <= 5) return TEETH;
		int edge = Math.min(Math.min(Math.min(x, 7 - x), Math.min(z, 7 - z)), 7 - y);
		if (edge == 0) return BONE;
		if (y >= 4 || y == 3 && z >= 3) return BRAIN;
		if ((x == 3 || x == 4) && z >= 4 && z <= 5) return BONE;
		return MEAT;
	}

	private static Matter head(double x, double y, double z) {
		return head(cell(x), cell(y), cell(z));
	}

	private static int cell(double v) {
		return Math.max(0, Math.min(7, (int) Math.floor(v * 8)));
	}

	/** Inside a trunk. {@code four}: it lies along z, its chest in front. */
	public static Matter trunk(double x, double y, double z, boolean four) {
		double up = four ? 1 - z : y, back = four ? y : z, front = four ? 1 - y : 1 - z;
		if (Math.abs(x - 0.5) < 0.1 && back > 0.72) return BONE;
		boolean skin = x < 0.12 || x > 0.88 || back > 0.85 || front > 0.85;
		if (up > 0.5) {
			if (skin) return (int) Math.floor(up * 14) % 2 == 0 ? BONE : MEAT;
			if (x > 0.3 && x < 0.56 && up > 0.6 && up < 0.82 && back > 0.2 && back < 0.62) return HEART;
			return LUNG;
		}
		return skin ? MEAT : GUT;
	}

	/** Inside an arm, a leg, a tail. */
	private static Matter limb(double x, double z) {
		return Math.abs(x - 0.5) < 0.2 && Math.abs(z - 0.5) < 0.2 ? BONE : MEAT;
	}

	/** Whatever is at this place of this part. */
	public static Matter at(BodyPart part, double x, double y, double z, boolean four) {
		if (part == BodyPart.HORN) return BONE;
		if (part.head()) return head(x, y, z);
		if (part == BodyPart.CHEST || part == BodyPart.BELLY || part.side()) return trunk(x, y, z, four);
		if (part.wing()) return Math.abs(y - 0.5) < 0.25 ? BONE : MEAT;
		return limb(x, z);
	}

	/** How many little blocks a round of this power throws: a 1911 ten, a Deagle nineteen, a sniper rifle the most. */
	public static int pieces(double power) {
		return (int) Math.max(3, Math.min(MOST, Math.round(10 * Math.pow(power, 1.3))));
	}

	/**
	 * What one round throws out: how many of each kind, four bits a kind ({@link #count}). In at {@code a}, out at {@code b}.
	 * Where head blocks went it is what those blocks held; elsewhere what lay along the line, wider for a stronger round.
	 */
	public static int spill(Creatures.Stuff stuff, BodyPart part, Vector3f a, Vector3f b, boolean four, long headWas, long headNow, double power) {
		if (stuff != Creatures.Stuff.FLESH && stuff != Creatures.Stuff.DRY && stuff != Creatures.Stuff.BONE || part == BodyPart.SHELL) return 0;
		int[] found = new int[ALL.length];
		long gone = headNow & ~headWas;
		double n = pieces(power);
		if (gone != 0) {
			for (int z = 0; z < 8; z++) for (int y = 0; y < 8; y++) for (int x = 0; x < 8; x++) {
				if ((gone & HeadGrid.bit(x / 2, y / 2, z / 2)) != 0) found[head(x, y, z).ordinal()]++;
			}
		} else {
			double wide = 0.03 + 0.05 * power;
			for (int i = 0; i < STEPS; i++) {
				double t = (i + 0.5) / STEPS, x = a.x + (b.x - a.x) * t, y = a.y + (b.y - a.y) * t, z = a.z + (b.z - a.z) * t;
				found[at(part, x, y, z, four).ordinal()] += 2;
				for (int s = -1; s <= 1; s += 2) {
					found[at(part, x + s * wide, y, z, four).ordinal()]++;
					found[at(part, x, y + s * wide, z, four).ordinal()]++;
				}
			}
			// The body holds together round the hole: less comes out than from a head that bursts.
			n = Math.max(2, n * (part.head() || part == BodyPart.CHEST || part == BodyPart.BELLY || part.side() ? 0.6 : 0.4));
		}
		if (stuff == Creatures.Stuff.BONE) {
			// Nothing but bone in a skeleton.
			int all = 0;
			for (int i = 0; i < found.length; i++) if (i != TEETH.ordinal()) {
				all += found[i];
				found[i] = 0;
			}
			found[BONE.ordinal()] = all;
		}
		return share(found, (int) Math.round(n));
	}

	/** Shares {@code n} blocks out by what was found, at least one of everything there was, most first. */
	private static int share(int[] found, int n) {
		int all = 0;
		for (int f : found) all += f;
		if (all == 0) return 0;
		int[] out = new int[found.length];
		int used = 0;
		for (int i = 0; i < found.length; i++) if (found[i] > 0) {
			out[i] = Math.min(15, Math.max(1, (int) ((long) found[i] * n / all)));
			used += out[i];
		}
		while (used < n) {
			int best = -1;
			double want = 0;
			for (int i = 0; i < found.length; i++) if (found[i] > 0 && out[i] < 15) {
				double w = found[i] / (double) (out[i] + 1);
				if (w > want) {
					want = w;
					best = i;
				}
			}
			if (best < 0) break;
			out[best]++;
			used++;
		}
		int packed = 0;
		for (int i = 0; i < out.length; i++) packed |= out[i] << i * 4;
		return packed;
	}

	/** How many of this kind are in a {@link #spill}. */
	public int count(int spill) {
		return spill >>> ordinal() * 4 & 15;
	}

	public static int total(int spill) {
		int n = 0;
		for (Matter m : ALL) n += m.count(spill);
		return n;
	}

	/** A round this strong goes right through a body and leaves a torn hole behind it (a rifle or a Deagle; not a 1911). */
	public static boolean leaves(double power) {
		return power >= 1.35;
	}
}
