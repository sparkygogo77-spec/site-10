package com.sparky.lanternring.wound;

import org.joml.Quaternionf;

/**
 * 🩸 BULLETWOUND: how wounds change the way a body moves, laid over whatever it was doing: a caved side leans the trunk over
 * it and lets that arm hang low and nearly still; a bad leg drags, stiff and turned out, and the body drops onto it every
 * step; a hit neck lets the head loll. Plain maths for the zombie's skeleton, run on both sides.
 */
public final class WoundPose {
	private WoundPose() {
	}

	/** The limp at this moment of the stride: {@code lean} over the bad side (+ is the body's left), {@code drop} down, {@code pitch} forward, radians and blocks. */
	public record Gait(float lean, float drop, float pitch, float dragL, float dragR) {
	}

	/** {@code stride} runs 0 to 1 over two steps; {@code going} is 0 standing to 1 walking. */
	public static Gait gait(Wounds w, float stride, float going) {
		float lean = 0.15f * w.dentL - 0.15f * w.dentR, drop = 0, pitch = 0.07f * (w.dentL + w.dentR), dl = 0, dr = 0;
		float wave = stride * (float) (Math.PI * 2);
		if (w.legL > 0) {
			float on = Math.max(0, (float) Math.sin(wave)) * going;
			lean += 0.06f + 0.16f * on;
			drop += 0.09f * on;
			dl = 1;
		}
		if (w.legR > 0) {
			float on = Math.max(0, (float) -Math.sin(wave)) * going;
			lean -= 0.06f + 0.16f * on;
			drop += 0.09f * on;
			dr = 1;
		}
		return new Gait(lean, drop, pitch, dl, dr);
	}

	private static final ThreadLocal<Quaternionf[]> Q = ThreadLocal.withInitial(() -> new Quaternionf[] {new Quaternionf(), new Quaternionf()});

	/** For a zombie rig: {@code trs} is the node's pose under its parent (see {@link Rig.Mod}). Nodes left of the middle are its own left. */
	public static void zombie(Wounds w, Gait g, float stride, float going, boolean crawling, float restX, String name, float[] trs) {
		boolean left = restX < 0;
		Quaternionf q = Q.get()[0].set(trs[3], trs[4], trs[5], trs[6]);
		switch (name) {
			case "body" -> {
				if (crawling) return;
				trs[1] -= g.drop;
				q.premul(Q.get()[1].rotationZ(g.lean).rotateX(-g.pitch));
			}
			case "head" -> {
				// The eyes stay on you: the head gives back half the lean. A hit neck lets it fall on its shoulder.
				if (w.neck > 0) q.premul(Q.get()[1].rotationZ(0.5f + 0.1f * (float) Math.sin(stride * Math.PI * 2)).rotateX(-0.25f));
				else if (!crawling) q.premul(Q.get()[1].rotationZ(-g.lean * 0.5f));
			}
			case "arm_left", "arm_right" -> {
				int dent = left ? w.dentL : w.dentR;
				if ((left ? w.armL : w.armR) == 0 && dent == 0) return;
				// Down with both of them hurt, they are still all it has to drag itself with.
				if (crawling && (w.armL > 0 || w.dentL > 0) && (w.armR > 0 || w.dentR > 0)) return;
				// It hangs: straight down whatever the trunk does, lower at the shoulder, with a small late swing.
				float swing = (float) Math.sin(stride * Math.PI * 2 - 1.1f) * 0.07f * going;
				Quaternionf hang = Q.get()[1].rotationZ(-g.lean * 0.8f + (left ? -0.05f : 0.05f)).rotateX(swing + (crawling ? -0.12f : 0.06f));
				q.slerp(hang, 0.9f);
				trs[1] -= 0.05f + 0.045f * dent;
				trs[0] += (left ? 1 : -1) * 0.03f * dent;
			}
			case "leg_left", "leg_right" -> {
				int leg = left ? w.legL : w.legR;
				if (leg == 0 || crawling) return;
				// Stiff, a step behind, the foot turned out and scraping.
				float lift = (float) Math.max(0, Math.sin(stride * Math.PI * 2 + (left ? Math.PI : 0)));
				Quaternionf drag = Q.get()[1].rotationY(left ? 0.4f : -0.4f).rotateX(-0.26f - 0.12f * lift * going).rotateZ((left ? -1 : 1) * 0.07f);
				q.slerp(drag, 0.68f);
				trs[1] += 0.02f;
			}
			default -> {
				return;
			}
		}
		trs[3] = q.x;
		trs[4] = q.y;
		trs[5] = q.z;
		trs[6] = q.w;
	}
}
