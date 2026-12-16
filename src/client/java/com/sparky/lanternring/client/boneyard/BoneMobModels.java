package com.sparky.lanternring.client.boneyard;

import com.sparky.lanternring.boneyard.BonePicker;
import com.sparky.lanternring.boneyard.MarrowHoarder;
import com.sparky.lanternring.boneyard.OssuaryLurker;
import com.sparky.lanternring.client.moon.life.MoonMobModels;
import com.sparky.lanternring.client.moon.life.MoonMobRenderer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * How the boneyard's creatures move (models from tools/boneyard_mobs.py). As with the moon's: each state is a pose or a motion
 * with a weight, summed every frame, so one grows out of the last. Model space: y down, the face toward -z; xRot + takes a
 * head down and a leg back; the "l" bones are at -x and for them zRot + swings the far end out (up, for a limb held level).
 */
public final class BoneMobModels {
	private static final float PI = Mth.PI;

	private BoneMobModels() {
	}

	static float sin(float a) {
		return Mth.sin(a);
	}

	static float cos(float a) {
		return Mth.cos(a);
	}

	/** 0 before a, 1 after b, eased between. */
	static float ease(float a, float b, float t) {
		float k = Mth.clamp((t - a) / (b - a), 0, 1);
		return k * k * (3 - 2 * k);
	}

	/** Up from a to b, down again by c. */
	static float bump(float a, float b, float c, float t) {
		return ease(a, b, t) * (1 - ease(b, c, t));
	}

	// ---------------------------------------------------------------- bone picker

	static final class Picker extends MoonMobModels.Rig {
		private final ModelPart body = part("body"), chest = part("chest"), hips = part("hips"), neck = part("neck"), neck2 = part("neck2"), head = part("head"),
				jaw = part("jaw"), tail = part("tail");
		private final ModelPart[] wing = pair("wing_%s"), tip = pair("wingtip_%s"), fore = pair("fore_%s"), foreShin = pair("foreshin_%s"), foreFoot = pair("forefoot_%s"),
				hind = pair("hind_%s"), hindShin = pair("hindshin_%s"), hindFoot = pair("hindfoot_%s");

		Picker(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, live = 1 - s.dead;
			float pick = s.w[BonePicker.PICK], alert = s.w[BonePicker.ALERT], skulk = s.w[BonePicker.SKULK], bite = s.w[BonePicker.BITE], flee = s.w[BonePicker.FLEE],
					cackle = s.w[BonePicker.CACKLE];
			float go = Math.min(1, s.walkAnimationSpeed * 1.6f) * live, ph = s.walkAnimationPos * 0.9f, open = s.a;
			look(neck2, head, s, 0.6f, 70);

			// The walk: diagonal pairs, a limp-hipped hyena roll; a bird's head bob on every step.
			for (int i = 0; i < 2; i++) {
				float f = ph + i * PI, h = ph + i * PI + PI, lf = Math.max(0, -sin(f)), lh = Math.max(0, -sin(h));
				fore[i].xRot += cos(f) * 0.55f * go;
				foreShin[i].xRot += lf * 0.7f * go;
				foreFoot[i].xRot -= cos(f) * 0.55f * go + lf * 0.5f * go;
				hind[i].xRot += cos(h) * 0.6f * go;
				hindShin[i].xRot -= lh * 0.6f * go;
				hindFoot[i].xRot -= cos(h) * 0.6f * go - lh * 0.4f * go;
			}
			body.y += Math.abs(sin(ph)) * -0.8f * go;
			hips.zRot += sin(ph) * 0.07f * go;
			neck2.z += sin(ph * 2) * 0.9f * go * (1 - skulk);

			// Head down to tear at bone, bobbing with each peck, the beak snapping.
			float peck = Math.max(0, sin(t * 0.85f));
			neck.xRot += pick * 0.95f;
			neck2.xRot += pick * (0.55f + 0.25f * peck);
			head.xRot += pick * (0.2f + 0.3f * peck);
			jaw.xRot += pick * 0.35f * Math.max(0, sin(t * 0.85f + 1.2f));
			chest.xRot += pick * 0.12f;

			// Alert: neck straight up, head cocked; skulking: low and level, legs bent.
			neck.xRot -= alert * 0.45f;
			neck2.xRot -= alert * 0.3f;
			head.zRot += alert * 0.25f * sin(t * 0.05f);
			float low = skulk * 3.2f + flee * 0.8f;
			body.y += low;
			for (int i = 0; i < 2; i++) {
				fore[i].y -= low;
				hind[i].y -= low;
				fore[i].xRot -= skulk * 0.4f;
				foreShin[i].xRot += skulk * 0.85f;
				foreFoot[i].xRot -= skulk * 0.45f;
				hind[i].xRot -= skulk * 0.55f;
				hindShin[i].xRot += skulk * 0.9f;
				hindFoot[i].xRot -= skulk * 0.35f;
			}
			neck.xRot += skulk * 0.55f;
			neck2.xRot += skulk * 0.75f;
			head.xRot -= skulk * 0.7f;
			tail.xRot += skulk * 0.4f - alert * 0.4f + sin(t * 0.13f) * 0.12f * live;

			// The dart: draw back, then the neck strikes out and the beak gapes.
			float back = bite * bump(0, 2.5f, 4.5f, s.since), snap = bite * bump(3.5f, 5, 10, s.since);
			neck.xRot += -0.5f * back + 0.7f * snap;
			neck2.xRot += -0.4f * back + 0.6f * snap;
			neck2.z -= snap * 2.5f;
			jaw.xRot += 0.55f * back + 0.3f * snap;
			body.z -= snap * 1.5f;

			// The cackle: head thrown back, the beak chattering, the whole body jerking with it.
			neck2.xRot -= cackle * 0.75f;
			head.xRot -= cackle * 0.45f;
			jaw.xRot += cackle * 0.5f * (0.5f + 0.5f * sin(t * 2.4f));
			chest.xRot += cackle * 0.06f * sin(t * 2.4f);
			body.y += cackle * 0.4f * sin(t * 2.4f);

			// Wings: folded, half out when it is wary, flung wide to flee or call, beating as it hops.
			float flap = sin(t * 1.3f) * (flee + cackle * 0.5f);
			for (int i = 0; i < 2; i++) {
				float m = i == 0 ? 1 : -1;
				wing[i].zRot += m * (open * 1.15f + flap * 0.45f);
				wing[i].yRot += m * open * 0.35f;
				tip[i].zRot += m * (open * 0.4f + flap * 0.35f);
				wing[i].xRot -= open * 0.25f;
				wing[i].zRot += m * s.dead * 0.6f;
			}
			head.zRot += s.hurt * 0.35f * sin(t * 2.2f);
		}
	}

	// ---------------------------------------------------------------- ossuary lurker

	static final class Lurker extends MoonMobModels.Rig {
		private final ModelPart head = part("head");
		private final ModelPart[] seg = {part("seg0"), part("seg1"), part("seg2"), part("seg3")}, mandible = pair("mandible_%s");
		private final ModelPart[][] leg = {pair("leg0_%s"), pair("leg1_%s"), pair("leg2_%s"), pair("leg3_%s")},
				shin = {pair("shin0_%s"), pair("shin1_%s"), pair("shin2_%s"), pair("shin3_%s")};

		Lurker(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, live = 1 - s.dead;
			float creep = s.w[OssuaryLurker.CREEP], freeze = s.w[OssuaryLurker.FREEZE], pounce = s.w[OssuaryLurker.POUNCE], bite = s.w[OssuaryLurker.BITE],
					scuttle = s.w[OssuaryLurker.SCUTTLE], tuck = Math.max(s.a, s.dead * 0.7f);
			float go = Math.min(1, s.walkAnimationSpeed * 1.8f) * live * (1 - tuck), ph = s.walkAnimationPos * (1.1f + 0.5f * scuttle);
			look(seg[0], head, s, 0.7f, 40);

			// Legs ripple back to front down each side, the two sides out of step; the body snakes between them.
			for (int i = 0; i < 4; i++) {
				for (int j = 0; j < 2; j++) {
					float m = j == 0 ? 1 : -1, p = ph - i * 1.05f + j * PI, lift = Math.max(0, sin(p));
					leg[i][j].yRot += m * cos(p) * 0.42f * go;
					leg[i][j].zRot += m * lift * 0.35f * go;
					shin[i][j].zRot -= m * lift * 0.2f * go;
				}
				if (i > 0) seg[i].yRot += sin(ph * 0.5f - i * 0.8f) * 0.1f * go;
			}

			// Hidden: belly on the ground, legs folded flat along it, the segments askew, a heap of old ribs.
			seg[0].y += 3 * tuck;
			for (int i = 0; i < 4; i++) {
				for (int j = 0; j < 2; j++) {
					float m = j == 0 ? 1 : -1;
					leg[i][j].zRot += m * 0.55f * tuck;
					leg[i][j].yRot += m * (i < 2 ? -0.45f : 0.45f) * tuck;
					shin[i][j].zRot -= m * 1.35f * tuck;
				}
				if (i > 0) seg[i].yRot += (i % 2 == 0 ? 0.22f : -0.28f) * s.a;
			}
			head.xRot += 0.3f * s.a;
			head.yRot += 0.25f * s.a;
			for (int j = 0; j < 2; j++) mandible[j].yRot += (j == 0 ? -1 : 1) * 0.2f * s.a;

			// Caught looking: stock still but for one leg's tremor.
			if (freeze > 0.05f) leg[1][0].zRot += freeze * Math.max(0, sin(t * 3.1f) - 0.85f) * 2;

			// Creeping it keeps its head low and its mandibles working.
			head.xRot += creep * 0.12f;
			float work = sin(t * 0.6f) * 0.12f * (creep + scuttle);
			mandible[0].yRot -= work;
			mandible[1].yRot += work;

			// The spring: straight as a spear, front legs flung forward, jaws wide.
			for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				leg[0][j].yRot -= m * pounce * 0.7f;
				leg[1][j].yRot -= m * pounce * 0.4f;
				leg[0][j].zRot += m * pounce * 0.5f;
				leg[2][j].yRot += m * pounce * 0.4f;
				leg[3][j].yRot += m * pounce * 0.6f;
				mandible[j].yRot += -m * pounce * 0.7f;
			}
			seg[0].xRot -= pounce * 0.18f;

			// Latched: jaws snap shut and open, the body heaving against the hold.
			float chew = Math.max(0, sin(s.since * 0.78f));
			for (int j = 0; j < 2; j++) mandible[j].yRot += (j == 0 ? -1 : 1) * bite * (0.6f - 0.75f * chew);
			head.xRot += bite * 0.25f * chew;
			seg[1].xRot += bite * 0.08f * sin(t * 1.6f);
			seg[0].z -= bite * chew * 1.2f;
			seg[0].zRot += s.hurt * 0.12f * sin(t * 2.4f);
		}
	}

	// ---------------------------------------------------------------- marrow hoarder

	static final class Hoarder extends MoonMobModels.Rig {
		private final ModelPart body = part("body"), chest = part("chest"), neck = part("neck"), head = part("head"), jaw = part("jaw");
		private final ModelPart[] front = pair("front_%s"), frontFoot = pair("frontfoot_%s"), back = pair("back_%s"), backFoot = pair("backfoot_%s"),
				arm = pair("arm_%s"), forearm = pair("forearm_%s"), tail = {part("tail1"), part("tail2"), part("tail3")};

		Hoarder(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, live = 1 - s.dead;
			float sleep = s.w[MarrowHoarder.SLEEP], stir = s.w[MarrowHoarder.STIR], wake = s.w[MarrowHoarder.WAKE], swipe = s.w[MarrowHoarder.SWIPE],
					slam = s.w[MarrowHoarder.SLAM], bite = s.w[MarrowHoarder.BITE];
			float down = Math.max(sleep + stir, s.dead), awake = 1 - down;
			float go = Math.min(1, s.walkAnimationSpeed * 1.5f) * awake, ph = s.walkAnimationPos * 0.55f;
			look(neck, head, s, 0.5f, 55 * awake + 5);

			// The heavy walk: corner to corner, the weight rolling over the planted legs, the head swinging low.
			for (int i = 0; i < 2; i++) {
				float f = ph + i * PI, b = f + PI, lf = Math.max(0, -sin(f)), lb = Math.max(0, -sin(b));
				front[i].xRot += cos(f) * 0.42f * go;
				frontFoot[i].xRot -= cos(f) * 0.42f * go - lf * 0.3f * go;
				front[i].y -= lf * 1.4f * go;
				back[i].xRot += cos(b) * 0.42f * go;
				backFoot[i].xRot -= cos(b) * 0.42f * go - lb * 0.3f * go;
				back[i].y -= lb * 1.4f * go;
			}
			body.zRot += sin(ph) * 0.05f * go;
			body.y += Math.abs(cos(ph)) * 0.8f * go;
			chest.yRot += cos(ph) * 0.05f * go;
			neck.yRot -= cos(ph) * 0.1f * go;
			neck.xRot += 0.15f * go;

			// Asleep: down on the hoard, legs folded under, chin on the gold, tail curled round, slow breaths.
			float breath = sin(t * 0.045f);
			float drop = down * 9;
			body.y += drop + breath * 0.6f * sleep;
			chest.xRot += breath * 0.015f * sleep;
			for (int i = 0; i < 2; i++) {
				float m = i == 0 ? 1 : -1;
				front[i].xRot -= 1.05f * down;
				frontFoot[i].xRot += 1.05f * down;
				back[i].xRot += 1.05f * down;
				backFoot[i].xRot -= 1.05f * down;
				front[i].zRot += m * 0.12f * down;
				back[i].zRot += m * 0.12f * down;
				arm[i].xRot += 0.9f * down;
				forearm[i].xRot -= 0.5f * down;
			}
			neck.xRot += 0.4f * sleep + 0.05f * stir;
			head.xRot += 0.15f * sleep;
			head.yRot += 0.3f * sleep;
			for (int i = 0; i < 3; i++) tail[i].yRot += (0.5f + 0.15f * i) * down + sin(t * 0.04f - i) * 0.08f * (awake + stir * 0.5f);
			// Stirring: the head lifts a little, turns toward the sound, and the jaw tastes the air.
			neck.xRot -= stir * 0.35f;
			head.yRot += stir * 0.25f * sin(t * 0.03f);
			jaw.xRot += stir * 0.08f * Math.max(0, sin(t * 0.09f));

			// Waking: up off the hoard, a great shake down the whole length, then the roar.
			float shake = wake * bump(2, 7, 13, s.since), roar = wake * bump(11, 16, 36, s.since);
			body.zRot += shake * 0.14f * sin(t * 1.5f);
			neck.zRot -= shake * 0.2f * sin(t * 1.5f + 0.6f);
			for (int i = 0; i < 3; i++) tail[i].yRot += shake * 0.3f * sin(t * 1.5f + i);
			neck.xRot -= roar * 0.75f;
			head.xRot -= roar * 0.25f;
			jaw.xRot += roar * 0.85f;
			chest.xRot -= roar * 0.08f;

			// Swipe: one long arm comes up and round, the chest twisting into it.
			float up = swipe * bump(0, 6, 9, s.since), across = swipe * bump(6, 9, 16, s.since);
			arm[1].xRot -= up * 1.5f + across * 0.9f;
			arm[1].yRot += across * 1.1f;
			forearm[1].xRot += up * 0.6f - across * 0.4f;
			chest.yRot -= up * 0.15f - across * 0.3f;
			neck.yRot += across * 0.2f;

			// Slam: rears onto its hind legs, both arms high, and comes down on everything in front.
			float rear = slam * ease(0, MarrowHoarder.SLAM_HITS - 4, s.since) * (1 - ease(MarrowHoarder.SLAM_HITS - 3, MarrowHoarder.SLAM_HITS, s.since));
			float crash = slam * bump(MarrowHoarder.SLAM_HITS - 2, MarrowHoarder.SLAM_HITS, MarrowHoarder.SLAM_HITS + 14, s.since);
			body.xRot -= rear * 0.5f - crash * 0.12f;
			for (int i = 0; i < 2; i++) {
				back[i].xRot += rear * 0.5f;
				backFoot[i].xRot -= rear * 0.5f;
				front[i].xRot -= rear * 0.65f;
				frontFoot[i].xRot += rear * 0.3f;
				arm[i].xRot -= rear * 2.3f + crash * 0.8f;
				forearm[i].xRot += rear * 0.7f - crash * 0.5f;
			}
			neck.xRot -= rear * 0.35f;
			jaw.xRot += rear * 0.5f;
			for (int i = 0; i < 3; i++) tail[i].xRot += rear * 0.18f;

			// Bite: the neck lunges and the long jaw slams shut on what is in front.
			float gape = bite * bump(0, 3, 6, s.since), lunge = bite * bump(3, 6, 13, s.since);
			neck.xRot += lunge * 0.35f - gape * 0.2f;
			neck.z -= lunge * 4;
			jaw.xRot += gape * 0.9f;

			// Hurt: a flinch; dying it sags down where it stood.
			neck.zRot += s.hurt * 0.12f * sin(t * 2);
			neck.xRot += s.dead * 0.6f;
			jaw.xRot += s.dead * 0.4f;
		}
	}
}
