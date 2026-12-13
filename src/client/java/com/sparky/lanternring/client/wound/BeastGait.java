package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.wound.Wounds;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;

/** 🩹 WOUNDSALL: the three-legged gait for the bodies that are not the game's models: the carriage horse's bones and the mammoth's. Same numbers as {@code WoundedModel.beast}. */
public final class BeastGait {
	private BeastGait() {
	}

	/** How the trunk goes: roll, pitch (head down is +), drop in leg lengths. */
	private static float[] trunk(Wounds w, float wave, float going) {
		float roll = 0, pitch = 0, drop = 0;
		int[] l = {w.foreL, w.foreR, w.legL, w.legR};
		for (int i = 0; i < 4; i++) if (l[i] > 0) {
			int k = i % 2, end = i / 2;
			float due = going * Math.max(0, Mth.sin(wave * 2 + (end == k ? 0 : Mth.PI))), deep = l[i] == 2 ? 1 : 0.5f;
			roll += (k == 0 ? 1 : -1) * deep * (0.05f + 0.05f * due);
			pitch += (end == 0 ? 1 : -1) * deep * (0.035f + 0.06f * due);
			drop += deep * (0.03f + 0.07f * due);
		}
		if (w.lame() > 0) drop -= Math.abs(Mth.sin(wave * 2)) * going * 0.1f;
		if (w.drags()) return new float[] {roll > 0 ? 0.08f : -0.08f, 0, 0.7f};
		return new float[] {roll + (w.dentL - w.dentR) * 0.035f, pitch, drop};
	}

	/** The carriage horse: bones {@code body neck head leg_fl shin_fl …}, turns in degrees the way the game's parts count them, shifts in pixels. */
	public static void horse(com.sparky.lanternring.client.carriage.CubeRig rig, float[][] pose, BodyHoles.Hurt h) {
		if (h == null) return;
		Wounds w = h.w();
		float deg = Mth.RAD_TO_DEG;
		float[] t = trunk(w, h.wave(), h.going());
		int body = rig.bone("body");
		pose[body][2] += t[0] * deg;
		pose[body][0] += t[1] * deg;
		pose[body][4] -= t[2] * 12;
		int[] l = {w.foreL, w.foreR, w.legL, w.legR};
		String[] n = {"fl", "fr", "hl", "hr"};
		for (int i = 0; i < 4; i++) {
			int leg = rig.bone("leg_" + n[i]), shin = rig.bone("shin_" + n[i]);
			boolean fore = i < 2;
			float out = i % 2 == 0 ? 1 : -1;
			if (w.drags()) {
				pose[leg][0] = fore ? -50 : 48;
				pose[leg][2] = -out * 48;
				pose[shin][0] = fore ? 70 : -40;
			} else if (l[i] == 2) {
				// Held up under it, shivering.
				pose[leg][0] = (fore ? -34 : -18) + 3 * Mth.sin(h.age() * 0.8f) + 9 * Mth.sin(h.wave() * 2) * h.going();
				pose[shin][0] = fore ? 78 : 52;
			} else if (l[i] == 1) {
				pose[leg][0] = pose[leg][0] * 0.42f + 5;
				pose[shin][0] *= 0.5f;
			} else {
				// What carries it goes against the trunk's lean, so the feet stay under it.
				pose[leg][0] -= t[1] * deg;
				pose[leg][2] -= t[0] * deg * 0.8f;
			}
		}
		if (w.neck > 0 || w.foreL + w.foreR > 0) pose[rig.bone("neck")][0] += (w.neck > 0 ? 14 : 0) - 8 * h.going() * Mth.sin(h.wave() * 2);
		if (w.tail > 0) pose[rig.bone("tail")][0] *= 0.4f;
	}

	/** The mammoth: its joints by node number (see creatures.json), the Builder's way: x turns lift the front, y up. */
	public static com.sparky.lanternring.client.mob.LmobModel.Mod mammoth(BodyHoles.Hurt h) {
		if (h == null || !h.w().moves()) return null;
		Wounds w = h.w();
		float[] t = trunk(w, h.wave(), h.going());
		return (node, r) -> {
			switch (node) {
				case 8, 14, 42, 48 -> {
					int bad = node == 8 ? w.foreL : node == 14 ? w.foreR : node == 42 ? w.legL : w.legR;
					if (w.drags()) turn(r, node == 8 || node == 14 ? 0.9f : -0.9f, node == 8 || node == 42 ? -0.35f : 0.35f);
					else if (bad == 2) turn(r, 0.5f + 0.02f * Mth.sin(h.age() * 0.5f) + 0.1f * Mth.sin(h.wave() * 2) * h.going(), 0);
					else if (bad == 1) turn(r, -0.1f, 0);
				}
				case 6, 12, 40, 46 -> {
					int bad = node == 6 ? w.foreL : node == 12 ? w.foreR : node == 40 ? w.legL : w.legR;
					if (bad == 2) turn(r, -0.95f, 0);
				}
				case 51 -> turn(r, -t[1] * 0.6f, -t[0] * 0.7f);
				case 33, 32, 31, 30, 29, 28, 27 -> {
					// The trunk curls in under the chin and shakes.
					if (w.trunk > 0) turn(r, -0.24f + 0.03f * Mth.sin(h.age() * 0.6f + node), 0);
				}
				default -> {
				}
			}
		};
	}

	private static void turn(float[] r, float x, float z) {
		Quaternionf q = new Quaternionf(r[3], r[4], r[5], r[6]).rotateX(x).rotateZ(z);
		r[3] = q.x;
		r[4] = q.y;
		r[5] = q.z;
		r[6] = q.w;
	}
}
