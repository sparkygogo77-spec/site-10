package com.sparky.lanternring.web;

import java.util.function.Function;

/**
 * WEB6: plays WEBPOSES' take for a player's leading web state on the body ({@link WebPoses#forState}), one per
 * player, stepped on the game's ticks and read between them. A new take starts from its first tick when its state
 * starts and eases in over the state's {@link WebState#enter} ticks; it holds its last tick while the state lasts
 * (a slingshot held for a long time stays drawn); when the state ends it fades out over that state's
 * {@link WebState#leave} ticks from where it stood, under the next take. States that share a take (the slingshot
 * pulled, then armed) keep its clock running. The arms are aimed along the lines afterwards
 * (WebShooterPoses), so the take moves the head, body and legs, and an arm only while it holds no line.
 */
public final class WebPosePlayer {
	/** The part order of a take: head, body, right arm, left arm, right leg, left leg (for a right-handed player). */
	public static final int HEAD = 0, BODY = 1, RARM = 2, LARM = 3, RLEG = 4, LLEG = 5;

	private static final class Layer {
		WebPoses.Take take;
		int age, prevAge;
		float w, prevW, step;
	}

	private final Function<String, WebPoses.Take> takes;
	private Layer now = new Layer(), old = new Layer();
	private String code;
	/** Ticks stepped, and takes started (tests). */
	public int ticks, started;

	public WebPosePlayer() {
		this(WebPoses::take);
	}

	/** A player reading its takes from {@code takes} (tests give their own). */
	public WebPosePlayer(Function<String, WebPoses.Take> takes) {
		this.takes = takes;
	}

	/** One game tick with {@code lead} the player's leading web state now. */
	public void tick(WebState lead) {
		ticks++;
		String want = lead == null ? null : lead.poseTake();
		for (Layer l : new Layer[] {now, old}) {
			l.prevAge = l.age;
			l.prevW = l.w;
		}
		if (want == null ? code != null : !want.equals(code)) {
			// The old take fades from where it stands; the new one starts at its first tick.
			Layer was = now;
			was.step = -1f / Math.max(1, leaveOf(code));
			old = was;
			now = new Layer();
			code = want;
			now.take = takes.apply(want);
			now.step = 1f / Math.max(1, lead == null ? 1 : lead.enter);
			if (now.take != null) started++;
		} else if (now.take != null) {
			now.age = Math.min(now.age + 1, now.take.ticks() - 1);
		}
		now.w = clamp(now.w + now.step);
		old.w = clamp(old.w + old.step);
		if (old.w <= 0f && old.prevW <= 0f) old.take = null;
	}

	/** How long the state that plays {@code code} takes to let go: the longest leave of the states that play it. */
	private static int leaveOf(String code) {
		int leave = 1;
		if (code == null) return leave;
		for (WebState s : WebState.values()) if (code.equals(s.poseTake())) leave = Math.max(leave, s.leave);
		return leave;
	}

	/** The take playing now (its code), or null. */
	public String code() {
		return now.take == null ? null : code;
	}

	/** The take's tick now (0 at the state's start, held at its last). */
	public int age() {
		return now.age;
	}

	/** How much of the takes is on the body between ticks, 0..1. */
	public float weight(float partial) {
		return Math.max(lerp(partial, now.prevW, now.w) * (now.take == null ? 0 : 1), lerp(partial, old.prevW, old.w) * (old.take == null ? 0 : 1));
	}

	/**
	 * The pose between ticks: six parts of {xRot, yRot, zRot (radians), x, y, z (pixels from the part's home)}, the
	 * fading take blended under the new one by their weights; null when no take is on the body.
	 */
	public float[][] pose(float partial) {
		float wn = now.take == null ? 0f : lerp(partial, now.prevW, now.w), wo = old.take == null ? 0f : lerp(partial, old.prevW, old.w);
		if (wn <= 0f && wo <= 0f) return null;
		float[][] a = wo > 0f ? sample(old, partial) : null, b = wn > 0f ? sample(now, partial) : null;
		if (a == null) return b;
		if (b == null) return a;
		float k = wn / (wn + wo);
		float[][] out = new float[6][6];
		for (int i = 0; i < 6; i++) for (int j = 0; j < 6; j++) out[i][j] = lerp(k, a[i][j], b[i][j]);
		return out;
	}

	private static float[][] sample(Layer l, float partial) {
		float[][][] p = l.take.parts();
		float at = lerp(partial, l.prevAge, l.age);
		int i = Math.min((int) Math.floor(at), p.length - 1), j = Math.min(i + 1, p.length - 1);
		float f = at - i;
		float[][] out = new float[6][6];
		for (int a = 0; a < 6; a++) for (int b = 0; b < 6; b++) out[a][b] = lerp(f, p[i][a][b], p[j][a][b]);
		return out;
	}

	private static float clamp(float v) {
		return Math.max(0f, Math.min(1f, v));
	}

	private static float lerp(float t, float a, float b) {
		return a + (b - a) * t;
	}
}
