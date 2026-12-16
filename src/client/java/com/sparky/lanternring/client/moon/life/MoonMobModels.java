package com.sparky.lanternring.client.moon.life;

import com.sparky.lanternring.moon.life.DustHopper;
import com.sparky.lanternring.moon.life.MoonSentinel;
import com.sparky.lanternring.moon.life.RilleStalker;
import com.sparky.lanternring.moon.life.Shellback;
import com.sparky.lanternring.moon.life.TubeBorer;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * How the moon's creatures move. Each model is bones from a .bbmodel (tools/moon_mobs.py); each state of a creature is a
 * pose or a motion with a weight (see Mood), and every frame adds up what is going on: so it lies down, gets up, opens its
 * mouth and shuts it along the way instead of jumping from clip to clip.
 *
 * <p>Model space: y down, the face toward -z. xRot + : a head goes down, a leg back, a tail up. The "l" bones are at -x;
 * for them zRot + is out at the foot and yRot + turns the front end out; "r" mirrors.
 */
public final class MoonMobModels {
	private static final float PI = Mth.PI;

	private MoonMobModels() {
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

	public abstract static class Rig extends EntityModel<MoonMobRenderer.State> {
		private final Function<String, ModelPart> parts;

		protected Rig(ModelPart root) {
			super(root);
			parts = root.createPartLookup();
		}

		/** A bone by name; a stand-in if the model was edited and lost it. */
		protected ModelPart part(String name) {
			ModelPart p = parts.apply(name);
			return p != null ? p : new ModelPart(List.of(), Map.of());
		}

		protected ModelPart[] pair(String name) {
			return new ModelPart[] {part(name.formatted("l")), part(name.formatted("r"))};
		}

		protected void look(ModelPart neck, ModelPart head, MoonMobRenderer.State s, float share, float most) {
			float y = Mth.clamp(s.yRot, -most, most) * Mth.DEG_TO_RAD, x = Mth.clamp(s.xRot, -45, 45) * Mth.DEG_TO_RAD;
			neck.yRot += y * (1 - share);
			neck.xRot += x * (1 - share);
			head.yRot += y * share;
			head.xRot += x * share;
		}
	}

	// ---------------------------------------------------------------- dust hopper

	static final class Hopper extends Rig {
		private final ModelPart body = part("body"), chest = part("chest"), head = part("head"), tail1 = part("tail1"), tail2 = part("tail2"), tuft = part("tuft");
		private final ModelPart[] ear = pair("ear_%s"), tip = pair("eartip_%s"), arm = pair("arm_%s"), thigh = pair("thigh_%s"), shin = pair("shin_%s"), foot = pair("foot_%s");

		Hopper(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, live = 1 - s.dead, air = s.a * live, down = 1 - air;
			float graze = s.w[DustHopper.GRAZE] * down, alert = s.w[DustHopper.ALERT] * down, sleep = s.w[DustHopper.SLEEP] * down, groom = s.w[DustHopper.GROOM] * down;
			if (s.isBaby) head.xScale = head.yScale = head.zScale = 1.35f;
			look(chest, head, s, 0.8f, 70);

			// Breathing, the nose always at work, the ears each on their own business.
			float breath = sin(t * (sleep > 0.5f ? 0.07f : 0.16f));
			body.y += breath * 0.12f * live;
			chest.xRot += breath * 0.02f;
			head.y += sin(t * 1.7f) * 0.08f * (1 - sleep) * live;
			for (int i = 0; i < 2; i++) {
				float m = i == 0 ? 1 : -1, own = sin(t * 0.07f + i * 2.3f);
				float flick = Math.max(0, sin(t * 0.043f + i * 1.9f) - 0.93f) * 9;
				ear[i].yRot += m * (own * 0.35f + flick) * (1 - sleep) * live;
				ear[i].xRot += -1.15f * graze - 2.0f * sleep + 0.15f * alert - air * (0.55f + 0.35f * s.b) + sin(t * 0.09f + i) * 0.05f;
				ear[i].zRot += -m * (0.2f * graze - 0.12f * alert + 0.15f * sleep);
				tip[i].xRot += -0.3f * sleep - 0.35f * air * s.b;
				arm[i].xRot += -0.55f * alert - 0.7f * air - groom * (1.75f + 0.35f * sin(t * 0.8f + i * 0.6f)) - 0.5f * sleep;
			}

			// Upright on its haunches to look, nose to the ground to graze, rolled up to sleep.
			float up = alert * 0.62f + groom * 0.45f;
			body.xRot -= up;
			chest.xRot -= up * 0.25f;
			chest.xRot += graze * 0.42f + sleep * 0.35f;
			head.xRot += up * 1.15f + graze * (0.75f + 0.12f * sin(t * 0.9f)) + sleep * 0.75f + groom * (0.45f + 0.12f * sin(t * 0.8f));
			float low = sleep * 3.2f + graze * 0.6f;
			body.y += low;
			float stretch = air * Math.max(0, s.b), reach = air * Math.max(0, -s.b), squash = 4 * air * (1 - air);
			body.y += squash * 1.6f;
			body.xRot += -0.4f * stretch + 0.28f * reach;
			for (int i = 0; i < 2; i++) {
				thigh[i].y -= low + squash * 1.6f;
				thigh[i].xRot += up + 1.15f * stretch - 0.75f * reach;
				shin[i].xRot += -0.75f * stretch + 0.35f * reach;
				foot[i].xRot += 1.25f * stretch + 0.35f * reach;
				thigh[i].zRot += (i == 0 ? 1 : -1) * 0.8f * s.dead;
			}
			// The tail balances every bound and curls round it asleep.
			tail1.xRot += -0.75f * stretch + 0.5f * reach - 0.35f * alert - 0.35f * sleep + sin(t * 0.11f) * 0.06f;
			tail2.xRot += -0.5f * stretch + 0.4f * reach + sin(t * 0.11f - 0.8f) * 0.1f;
			tail1.yRot += sleep * 1.0f + sin(t * 0.05f) * 0.22f * (1 - sleep);
			tail2.yRot += sleep * 1.1f + sin(t * 0.05f - 0.9f) * 0.3f * (1 - sleep);
			tuft.yRot += sleep * 0.7f;
			head.zRot += s.hurt * 0.25f * sin(t * 2);
		}
	}

	// ---------------------------------------------------------------- shellback

	static final class Back extends Rig {
		private final ModelPart body = part("body"), shell = part("shell"), neck = part("neck"), head = part("head"), jaw = part("jaw"), tail = part("tail"), tail2 = part("tail2");
		private final ModelPart[] front = pair("front_%s"), back = pair("back_%s"), stones = {part("crystal0"), part("crystal1"), part("crystal2")};

		Back(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, go = Math.min(1, s.walkAnimationSpeed * 3), ph = s.walkAnimationPos * 1.8f;
			float graze = s.w[Shellback.GRAZE], hide = s.w[Shellback.HIDE], peek = s.w[Shellback.PEEK], sleep = s.w[Shellback.SLEEP];
			if (s.isBaby) head.xScale = head.yScale = head.zScale = 1.3f;
			for (int i = 0; i < 3; i++) stones[i].visible = (s.bits >> i & 1) != 0 && !s.isBaby;
			look(neck, head, s, 0.6f, 50);

			// Corner to corner, the weight rolling over the standing pair.
			go *= 1 - Math.max(hide, sleep);
			for (int i = 0; i < 2; i++) {
				float f = ph + i * PI, b = ph + i * PI + PI * 0.9f;
				front[i].xRot += cos(f) * 0.42f * go;
				front[i].y -= Math.max(0, -sin(f)) * 1.3f * go;
				back[i].xRot += cos(b) * 0.42f * go;
				back[i].y -= Math.max(0, -sin(b)) * 1.3f * go;
			}
			body.zRot += sin(ph) * 0.055f * go;
			body.yRot += cos(ph) * 0.035f * go;
			body.y += Math.abs(cos(ph)) * 0.5f * go;
			neck.yRot -= cos(ph) * 0.06f * go;
			neck.xRot += sin(ph * 2) * 0.05f * go;

			float breath = sin(t * (sleep > 0.5f ? 0.05f : 0.09f));
			shell.y += breath * 0.14f;
			neck.xRot += breath * 0.03f + graze * 0.5f + sleep * 0.4f;
			head.xRot += graze * (0.2f + 0.06f * sin(t * 0.4f)) + sleep * 0.05f;
			jaw.xRot += graze * (0.18f + 0.18f * sin(t * 0.55f)) + s.hurt * 0.4f;
			tail.yRot += sin(t * 0.06f) * 0.25f * (1 - hide);
			tail2.yRot += sin(t * 0.06f - 0.8f) * 0.35f * (1 - hide);

			// In: the shell sits on the ground, everything soft under it.
			float in = Math.max(hide, s.dead * 0.9f), half = peek * 0.45f, drop = (in + sleep * 0.75f + half * 0.8f) * 6.6f;
			body.y += drop;
			for (int i = 0; i < 2; i++) {
				float m = i == 0 ? 1 : -1;
				front[i].y -= drop;
				back[i].y -= drop;
				front[i].x += m * in * 1.5f;
				back[i].x += m * in * 1.5f;
				front[i].z += in * 2;
				back[i].z -= in * 2;
				front[i].zRot += m * s.dead * 0.5f;
				back[i].zRot += m * s.dead * 0.5f;
			}
			neck.z += (hide + half * 0.7f) * 10;
			neck.y += hide * 1.2f;
			head.z += hide * 4;
			neck.xScale = neck.yScale = 1 - hide * 0.35f;
			tail.z -= in * 8;
			head.yRot += peek * sin(t * 0.16f) * 0.7f;
			neck.xRot += s.dead * 0.35f;
			shell.zRot += s.hurt * 0.07f * sin(t * 2.2f);
		}
	}

	// ---------------------------------------------------------------- rille stalker

	static final class Stalker extends Rig {
		private final ModelPart body = part("body"), chest = part("chest"), hips = part("hips"), neck = part("neck"), head = part("head"), jaw = part("jaw");
		private final ModelPart[] plates = {part("plate1"), part("plate2"), part("plate3")}, tail = {part("tail1"), part("tail2"), part("tail3")};
		private final ModelPart[] fore = pair("fore_%s"), arm = pair("arm_%s"), paw = pair("paw_%s");
		private final ModelPart[] thigh = pair("thigh_%s"), shin = pair("shin_%s"), hock = pair("hock_%s"), foot = pair("foot_%s");

		Stalker(ModelPart root) {
			super(root);
		}

		/** How far the hips come down when the legs fold by k (0 standing, 1 flat), in model units. */
		private static float sink(float k) {
			float f = Mth.lerp(k, 0.42f, 1.15f), g = Mth.lerp(k, 0.28f, 1.25f), a = Mth.lerp(k, 0.35f, 1.3f), b = Mth.lerp(k, 0.8f, 1.35f), c = Mth.lerp(k, 0.17f, 1.2f);
			float front = 18.4f - 9 * cos(f) - 10.6f * cos(g), back = 18.6f - 8 * cos(a) - 8 * cos(b) - 5.6f * cos(c);
			return Math.min(front, back);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks;
			float lurk = s.w[RilleStalker.LURK], crouch = s.w[RilleStalker.CROUCH], leap = s.w[RilleStalker.LEAP], bite = s.w[RilleStalker.BITE], howl = s.w[RilleStalker.HOWL],
					eat = s.w[RilleStalker.EAT], awake = (1 - lurk) * (1 - s.dead);
			float speed = Math.min(1.1f, s.walkAnimationSpeed) * awake * (1 - leap), run = ease(0.5f, 0.95f, s.walkAnimationSpeed) * awake * (1 - leap);
			float ph = s.walkAnimationPos * 0.66f, ready = s.a * awake;
			look(neck, head, s, 0.55f, 65);

			// Walking: each leg in turn, the hind foot into the fore foot's track. Running: pairs, the spine bending between.
			float[] walk = {0, PI, PI * 0.55f, PI * 1.55f}, gallop = {0, 0.5f, PI * 0.95f, PI * 0.95f + 0.4f};
			for (int i = 0; i < 2; i++) {
				float f = ph * (1 + run * 0.25f) + Mth.lerp(run, walk[i], gallop[i]), h = ph * (1 + run * 0.25f) + Mth.lerp(run, walk[i + 2], gallop[i + 2]);
				float a = 0.5f + 0.25f * run, lf = Math.max(0, -sin(f)), lh = Math.max(0, -sin(h));
				fore[i].xRot += cos(f) * a * speed - lf * 0.25f * speed;
				arm[i].xRot += lf * 0.9f * speed;
				paw[i].xRot += lf * 0.5f * speed - cos(f) * a * 0.55f * speed * (1 - lf);
				thigh[i].xRot += cos(h) * a * speed - lh * 0.45f * speed;
				shin[i].xRot += lh * 0.8f * speed;
				hock[i].xRot -= lh * 0.5f * speed;
				foot[i].xRot += lh * 0.5f * speed - cos(h) * a * 0.5f * speed * (1 - lh);
			}
			body.y += sin(ph * 2) * 0.5f * speed * (1 - run) + sin(ph * 1.25f) * 2.2f * run;
			body.xRot += sin(ph * 1.25f + 0.9f) * 0.12f * run;
			chest.xRot -= sin(ph * 1.25f) * 0.14f * run;
			hips.xRot += sin(ph * 1.25f) * 0.2f * run;
			chest.yRot += cos(ph) * 0.07f * speed * (1 - run);
			hips.yRot -= cos(ph) * 0.09f * speed * (1 - run);
			neck.xRot += 0.22f * ready * (1 - howl) - sin(ph * 1.25f) * 0.1f * run;
			head.xRot -= 0.16f * ready * (1 - howl);

			// Folding: flat for a boulder, half for the spring, dropping as it dies.
			float fold = Math.max(lurk, Math.max(crouch * 0.5f, Math.max(eat * 0.22f, s.dead * 0.85f))), sink = sink(fold);
			body.y += sink;
			for (int i = 0; i < 2; i++) {
				fore[i].xRot += 0.73f * fold;
				arm[i].xRot -= 1.7f * fold;
				paw[i].xRot += 0.97f * fold;
				thigh[i].xRot -= 0.95f * fold;
				shin[i].xRot += 1.5f * fold;
				hock[i].xRot -= 1.58f * fold;
				foot[i].xRot += 1.03f * fold;
				fore[i].zRot += (i == 0 ? 1 : -1) * (0.12f * lurk + 0.3f * s.dead);
				thigh[i].zRot += (i == 0 ? 1 : -1) * (0.15f * lurk + 0.3f * s.dead);
			}
			neck.xRot += 0.95f * lurk;
			head.xRot += 0.35f * lurk;
			neck.z += 2.5f * lurk;
			for (int i = 0; i < 3; i++) {
				tail[i].yRot += lurk * (0.95f + 0.12f * i) + sin(t * 0.09f - i * 0.8f) * (0.12f + 0.08f * i) * awake;
				tail[i].xRot += -0.22f * lurk * (i == 0 ? 1.6f : 0) + 0.18f * ready + (crouch * 0.25f + leap * 0.1f) + sin(t * 0.07f - i) * 0.05f * awake;
			}

			// Gathering: the hind end wriggles. In the air: long as a spear, then the forepaws come down first.
			hips.yRot += crouch * sin(t * 1.5f) * 0.11f;
			hips.y -= crouch * 1.5f;
			neck.xRot += crouch * 0.12f;
			float rise = Mth.clamp(s.b, -1, 1);
			body.xRot += leap * -rise * 0.55f;
			for (int i = 0; i < 2; i++) {
				fore[i].xRot += leap * (-1.35f + 0.25f * rise);
				arm[i].xRot += leap * 0.45f;
				paw[i].xRot += leap * 0.35f;
				thigh[i].xRot += leap * (0.95f + 0.2f * rise);
				shin[i].xRot += leap * -0.35f;
				hock[i].xRot += leap * 0.35f;
				foot[i].xRot += leap * 0.75f;
			}
			tail[0].xRot -= leap * rise * 0.3f;

			// The bite: back, open, and through.
			float back = bite * bump(0, 2.5f, 5, s.since), snap = bite * bump(3, 5.5f, 12, s.since);
			neck.z += back * 2.5f - snap * 4;
			neck.xRot += -back * 0.35f + snap * 0.3f;
			jaw.xRot += back * 0.85f + snap * 0.1f + leap * 0.75f + howl * (0.6f + 0.07f * sin(t * 2.4f)) + ready * 0.07f * (1 + sin(t * 0.5f)) + s.hurt * 0.5f;
			head.xRot -= back * 0.25f + leap * 0.2f;
			chest.xRot += snap * 0.12f;

			// The call: head high, every plate up. The meal: down, and tearing.
			neck.xRot -= howl * 0.72f;
			head.xRot -= howl * 0.22f;
			chest.xRot -= howl * 0.14f;
			neck.xRot += eat * (0.75f + 0.1f * sin(t * 0.45f));
			head.xRot += eat * 0.25f;
			head.zRot += eat * sin(t * 0.9f) * 0.3f * Math.max(0, sin(t * 0.17f));
			jaw.xRot += eat * (0.2f + 0.2f * sin(t * 0.9f));
			float hackles = ready * 0.16f + howl * 0.22f + crouch * 0.12f + leap * 0.1f + s.hurt * 0.2f;
			for (int i = 0; i < 3; i++) plates[i].xRot -= hackles + Math.max(0, sin(t * 0.14f - i * 0.9f)) * 0.035f * awake + sin(ph * 2 - i) * 0.02f * speed;
			float breath = sin(t * (lurk > 0.5f ? 0.04f : 0.13f + 0.1f * run));
			chest.xScale = 1 + breath * (lurk > 0.5f ? 0.004f : 0.015f);
			body.zRot += s.hurt * 0.12f * sin(t * 2);
		}
	}

	// ---------------------------------------------------------------- moon sentinel

	static final class Sentinel extends Rig {
		private final ModelPart pelvis = part("pelvis"), torso = part("torso"), head = part("head"), core = part("core"), hammer = part("hammer"), hand = part("hand_l");
		private final ModelPart[] arm = pair("arm_%s"), fore = pair("fore_%s"), leg = pair("leg_%s"), shin = pair("shin_%s");

		Sentinel(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, kneel = s.w[MoonSentinel.STATUE], wake = s.w[MoonSentinel.WAKE], slam = s.w[MoonSentinel.SLAM], stuck = s.w[MoonSentinel.STUCK],
					sweep = s.w[MoonSentinel.SWEEP], live = (1 - kneel) * (1 - s.dead);
			float go = Math.min(1, s.walkAnimationSpeed * 2.4f) * live * (1 - Math.max(stuck, slam)), ph = s.walkAnimationPos * 0.8f;
			head.yRot += Mth.clamp(s.yRot, -55, 55) * Mth.DEG_TO_RAD * live;
			head.xRot += Mth.clamp(s.xRot, -30, 30) * Mth.DEG_TO_RAD * live;

			// The walk: it falls onto each foot, and everything above is late.
			for (int i = 0; i < 2; i++) {
				float f = ph + i * PI, lift = Math.max(0, -sin(f));
				leg[i].xRot += (cos(f) * 0.44f - lift * 0.35f) * go;
				shin[i].xRot += lift * 0.75f * go;
				arm[i].xRot += -cos(f - 0.45f) * (i == 0 ? 0.3f : 0.14f) * go;
				fore[i].xRot -= (0.14f + 0.1f * sin(f)) * go;
			}
			pelvis.y += Math.abs(cos(ph)) * 1.3f * go;
			pelvis.zRot += sin(ph) * 0.05f * go;
			torso.yRot += cos(ph - 0.35f) * 0.13f * go;
			torso.zRot -= sin(ph - 0.4f) * 0.07f * go;
			torso.xRot += 0.07f * go;
			head.yRot -= cos(ph - 0.35f) * 0.1f * go;
			torso.y += sin(t * 0.07f) * 0.18f * live;
			arm[0].zRot += (0.05f + 0.02f * sin(t * 0.07f)) * live;

			// Kneeling: one knee up, one down, the hammer set on its head, the chin on its chest.
			float k = Math.max(kneel, s.dead * 0.75f);
			pelvis.y += 9.4f * k;
			leg[0].xRot -= 1.47f * k;
			shin[0].xRot += 1.47f * k;
			leg[1].xRot += 0.2f * k;
			shin[1].xRot += 1.33f * k;
			torso.xRot += 0.28f * kneel;
			head.xRot += 0.42f * kneel;
			arm[0].xRot -= 0.85f * kneel;
			fore[0].xRot -= 0.5f * kneel;
			arm[0].zRot -= 0.16f * kneel;
			arm[1].xRot -= 0.62f * kneel;
			fore[1].xRot += 0.3f * kneel;

			// Waking: stone grates, the head comes up before the body does.
			float shiver = wake * (1 - ease(20, 38, s.since));
			torso.zRot += shiver * sin(t * 2.6f) * 0.03f;
			head.xRot -= wake * bump(4, 18, 40, s.since) * 0.5f;
			arm[1].zRot -= shiver * sin(t * 2.2f) * 0.04f;

			// The slam: up over its head, everything behind it, and stuck.
			float at = s.since, raise = slam * ease(0, 12, at), fall = slam * ease(13.5f, 19, at) + stuck;
			fall = Math.min(1, fall);
			raise = Math.max(0, raise - fall);
			float tug = stuck * Math.max(0, sin(t * 0.42f)) * ease(10, 22, at);
			arm[1].xRot += -2.85f * raise - 1.05f * fall + 0.12f * tug;
			fore[1].xRot += -0.45f * raise - 0.1f * fall;
			arm[1].zRot += 0.22f * raise + 0.2f * fall;
			torso.xRot += -0.38f * raise + 0.78f * fall - 0.1f * tug;
			torso.yRot += 0.2f * raise - 0.16f * fall;
			head.xRot += 0.3f * raise - 0.55f * fall;
			arm[0].xRot += -0.9f * raise + 0.5f * fall;
			pelvis.y += -0.8f * raise + 4.2f * fall;
			pelvis.z -= 2.5f * fall;
			leg[0].xRot += -0.25f * raise - 0.85f * fall;
			shin[0].xRot += 0.2f * raise + 0.95f * fall;
			leg[1].xRot += 0.2f * raise + 0.3f * fall;
			shin[1].xRot += 0.1f * raise + 0.42f * fall;

			// The sweep: the fist drawn far back, then round with the whole body behind it.
			float draw = sweep * bump(0, 7, 12, at), swing = sweep * ease(8, 13, at) * (1 - ease(17, 26, at));
			torso.yRot += draw * 0.85f - swing * 1.05f;
			head.yRot -= draw * 0.6f - swing * 0.7f;
			arm[0].xRot -= draw * 0.5f + swing * 1.35f;
			arm[0].zRot += draw * 0.9f + swing * 0.75f;
			fore[0].xRot -= draw * 0.6f + swing * 0.1f;
			leg[0].xRot += swing * 0.25f;
			leg[1].xRot -= swing * 0.3f;
			shin[1].xRot += swing * 0.25f;

			// Broken: the light goes, then it comes apart from the top.
			float d = s.dead;
			torso.xRot += d * 0.5f;
			head.y += d * d * 16;
			head.z -= d * d * 9;
			head.xRot += d * 1.4f;
			head.zRot += d * 0.7f;
			arm[0].y += d * d * 14;
			arm[0].zRot += d * 0.6f;
			arm[1].y += d * d * 12;
			arm[1].zRot -= d * 0.4f;
			torso.zRot += s.hurt * 0.04f * sin(t * 2.5f);
			float pulse = stuck * (0.35f + 0.2f * sin(t * 0.8f)) + wake * 0.2f;
			core.xScale = core.yScale = 1 + pulse;
		}
	}

	// ---------------------------------------------------------------- tube borer

	static final class BorerHead extends Rig {
		private final ModelPart skull = part("skull"), up = part("petal_u"), down = part("petal_d"), left = part("petal_l"), right = part("petal_r");
		private final ModelPart[][] feeler = {pair("feeler0_%s"), pair("feeler1_%s")}, end = {pair("feeler0_%s2"), pair("feeler1_%s2")};

		BorerHead(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, sleep = s.w[TubeBorer.SLEEP], listen = s.w[TubeBorer.LISTEN], hunt = s.w[TubeBorer.HUNT], lunge = s.w[TubeBorer.LUNGE], chew = s.w[TubeBorer.CHEW],
					stun = Math.max(s.w[TubeBorer.STUNNED], s.dead), dive = s.w[TubeBorer.DIVE], at = s.since;
			float wind = lunge * ease(0, 12, at), shut = lunge * ease(TubeBorer.OPENS + 7, TubeBorer.OPENS + 11, at);

			float[] open = new float[4];
			for (int i = 0; i < 4; i++) {
				float own = i * PI / 2;
				open[i] = sleep * (0.03f + 0.03f * sin(t * 0.06f)) + listen * (0.12f + 0.1f * Math.max(0, sin(t * 0.22f + own))) + hunt * (0.16f + 0.1f * sin(t * 0.55f + own))
						+ Math.max(0, wind - shut) * (1.02f + 0.05f * sin(t * 2.1f + own)) + chew * (0.18f + 0.3f * Math.abs(sin(t * 0.5f + (i & 1) * 0.5f)))
						+ stun * (0.95f + 0.07f * sin(t * 0.18f + own)) + dive * 0.08f * (1 + sin(t * 1.3f + own)) + s.hurt * 0.25f;
			}
			up.xRot -= open[0];
			down.xRot += open[1] * 0.85f;
			left.yRot += open[2];
			right.yRot -= open[3];
			up.zRot += (hunt + dive) * sin(t * 0.7f) * 0.04f;
			down.zRot -= (hunt + dive) * sin(t * 0.7f) * 0.04f;

			// Asleep its chin is on the rock; a sound lifts it and it turns from side to side; the lunge starts from drawn up.
			skull.y += sleep * (1.6f + 0.4f * sin(t * 0.06f)) - listen * (5 + sin(t * 0.13f)) + stun * 2.2f - Math.max(0, wind - ease(TubeBorer.OPENS, TubeBorer.OPENS + 3, at)) * 4;
			skull.xRot += sleep * 0.09f - listen * 0.2f + hunt * sin(t * 0.21f) * 0.035f + stun * 0.2f - Math.max(0, wind - ease(TubeBorer.OPENS, TubeBorer.OPENS + 3, at)) * 0.28f;
			skull.yRot += listen * sin(t * 0.11f) * 0.28f + hunt * sin(t * 0.17f) * 0.07f + stun * sin(t * 0.13f) * 0.1f;
			skull.zRot += hunt * sin(t * 0.17f + 0.6f) * 0.05f + stun * 0.16f * sin(t * 0.09f) + s.hurt * 0.08f * sin(t * 2) + dive * sin(t * 0.9f) * 0.1f;
			skull.z += Math.max(0, wind - ease(TubeBorer.OPENS, TubeBorer.OPENS + 3, at)) * 6;

			// The feelers do the listening: spread and trembling; swept back at speed; limp when it is stuck.
			for (int f = 0; f < 2; f++) {
				for (int i = 0; i < 2; i++) {
					float m = i == 0 ? 1 : -1, own = f * 1.7f + i * 0.9f;
					feeler[f][i].yRot += m * (listen * (0.25f + 0.07f * sin(t * 1.9f + own)) + (hunt * 0.15f + lunge * 0.9f + dive * 1.1f) + 0.14f * sin(t * 0.14f + own));
					feeler[f][i].xRot += 0.12f * sin(t * 0.11f + own) + stun * 0.55f + sleep * 0.4f;
					end[f][i].yRot += m * (0.25f * sin(t * 0.14f + own - 0.8f) + listen * 0.12f * sin(t * 1.9f + own) - sleep * 0.4f);
					end[f][i].xRot += 0.2f * sin(t * 0.11f + own - 0.8f) + stun * 0.5f;
				}
			}
		}
	}

	/** One ring, and the tail end: waves run down them from the head. */
	static final class BorerRing extends Rig {
		private final ModelPart ring = part("ring"), plate = part("plate"), tail1 = part("tail1"), tail2 = part("tail2"), sting = part("sting");
		private final ModelPart[] foot = pair("foot_%s");

		BorerRing(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, n = s.b, go = s.a, limp = Math.max(s.w[TubeBorer.STUNNED] * 0.4f, s.dead);
			// Squeezed long and thin, then short and fat: that is how it travels. Asleep the same wave is its breath.
			float wave = sin(t * (0.07f + 0.35f * go) - n * 0.95f), deep = 0.018f + 0.06f * go;
			ring.xScale = 1 + wave * deep;
			ring.yScale = 1 + wave * deep;
			ring.zScale = 1.06f - wave * deep * 1.2f;
			plate.xRot -= Math.max(0, wave) * (0.02f + 0.09f * go);
			ring.zRot += sin(t * 0.21f - n * 0.6f) * 0.06f * go + limp * 0.22f * sin(n * 2.4f);
			ring.y += limp * 2.4f;
			ring.yRot += sin(t * 0.17f - n * 0.5f) * 0.05f * go;
			for (int i = 0; i < 2; i++) {
				foot[i].xRot += sin(t * 0.5f * Math.max(0.2f, go) - n * 0.95f + i * 0.4f) * 0.5f * go;
				foot[i].zRot += (i == 0 ? 1 : -1) * (0.1f * Math.max(0, wave) * go + limp * 0.5f);
			}
			float lash = 0.1f + 0.28f * go + 0.35f * s.w[TubeBorer.LUNGE];
			tail1.yRot += sin(t * 0.16f - 0.4f) * lash * 0.6f;
			tail2.yRot += sin(t * 0.16f - 1.1f) * lash;
			sting.yRot += sin(t * 0.16f - 1.8f) * lash * 1.3f;
			sting.xRot += 0.25f * (1 - limp) + sin(t * 0.1f) * 0.1f;
		}
	}
}
