package com.sparky.lanternring.moon.life;

/**
 * What a moon creature is doing, as its drawing sees it. The server says one number; here every number has a weight that
 * rises when it begins and falls when it ends, so one pose always grows out of the last and nothing ever snaps.
 */
public final class Mood {
	public final float[] now, before;
	private final int[] fade;
	/** The state playing and how many ticks it has played. */
	public int state = -1, since;

	/** {@code fade}: ticks each state takes to come in, in order of the states. */
	public Mood(int... fade) {
		this.fade = fade;
		now = new float[fade.length];
		before = new float[fade.length];
	}

	public void tick(int wanted) {
		if (state < 0) now[wanted] = before[wanted] = 1;
		if (state != wanted) {
			state = wanted;
			since = 0;
		} else {
			since++;
		}
		// All of them change at the pace of the one coming in, so together they always make one whole.
		float step = 1f / fade[wanted];
		float rest = 1 - now[wanted], left = Math.max(0, rest - step);
		for (int i = 0; i < now.length; i++) {
			before[i] = now[i];
			if (i != wanted) now[i] = rest <= 0 ? 0 : now[i] * left / rest;
		}
		now[wanted] = 1 - left;
	}

	/** Weight between two ticks, eased at both ends. */
	public float get(int i, float partial) {
		float w = before[i] + (now[i] - before[i]) * partial;
		return w * w * (3 - 2 * w);
	}
}
