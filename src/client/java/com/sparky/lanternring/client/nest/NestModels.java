package com.sparky.lanternring.client.nest;

import com.sparky.lanternring.client.moon.life.MoonMobModels;
import com.sparky.lanternring.client.moon.life.MoonMobRenderer;
import com.sparky.lanternring.nest.BroodQueen;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * 🕷 How the nest's creatures move (models from tools/nest_mobs.py). As with the moon's and the boneyard's: every state is a
 * pose or a motion with a weight, summed each frame, so one always grows out of the last. Model space: y down, the face
 * toward -z; for the "l" bones zRot + lifts the far end, "r" mirrors.
 */
final class NestModels {
	private static final float PI = Mth.PI;

	private NestModels() {
	}

	static float ease(float a, float b, float t) {
		float k = Mth.clamp((t - a) / (b - a), 0, 1);
		return k * k * (3 - 2 * k);
	}

	static float bump(float a, float b, float c, float t) {
		return ease(a, b, t) * (1 - ease(b, c, t));
	}

	// ---------------------------------------------------------------- the Brood Queen

	static final class Queen extends MoonMobModels.Rig {
		private final ModelPart body = part("body"), thorax = part("thorax"), head = part("head"), abdomen = part("abdomen"), spinner = part("spinner");
		private final ModelPart[] chel = pair("chel_%s"), fang = pair("fang_%s"), palp = pair("palp_%s");
		private final ModelPart[][] hip = new ModelPart[4][], femur = new ModelPart[4][], tibia = new ModelPart[4][], tarsus = new ModelPart[4][];

		Queen(ModelPart root) {
			super(root);
			for (int i = 0; i < 4; i++) {
				hip[i] = pair("hip" + i + "_%s");
				femur[i] = pair("femur" + i + "_%s");
				tibia[i] = pair("tibia" + i + "_%s");
				tarsus[i] = pair("tarsus" + i + "_%s");
			}
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, live = 1 - s.dead, since = s.since;
			float prowl = s.w[BroodQueen.PROWL], bite = s.w[BroodQueen.BITE], rear = s.w[BroodQueen.REAR], spit = s.w[BroodQueen.SPIT],
					shriek = s.w[BroodQueen.SHRIEK], hang = s.w[BroodQueen.HANG], drop = s.w[BroodQueen.DROP], stun = s.w[BroodQueen.STUNNED];
			boolean acid = s.bits == BroodQueen.ACID;
			float go = Math.min(1, s.walkAnimationSpeed * 1.6f) * live * (1 - stun), ph = s.walkAnimationPos * 0.85f;
			look(thorax, head, s, 0.7f, 35);

			// The walk: the alternating tetrapod (L1 R2 L3 R4 against R1 L2 R3 L4), each foot lifting and reaching forward.
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1, p = ph + ((i + j) % 2) * PI, lift = Math.max(0, Mth.sin(p));
				hip[i][j].yRot += m * Mth.cos(p) * 0.32f * go;
				femur[i][j].zRot += m * lift * 0.32f * go;
				tibia[i][j].zRot -= m * lift * 0.12f * go;
			}
			body.y += Math.abs(Mth.sin(ph)) * -0.5f * go;
			// Breathing and the never-still palps and spinnerets: never static, but not fast.
			abdomen.xRot += Mth.sin(t * 0.06f) * 0.03f * live;
			spinner.xRot += Mth.sin(t * 0.11f) * 0.12f * live;
			for (int j = 0; j < 2; j++) palp[j].xRot += Mth.sin(t * 0.17f + j * 1.7f) * 0.18f * live;

			// Bite: rear back, the chelicerae spread, then a lunge and the fangs slam shut.
			float back = bite * bump(0, 4, BroodQueen.BITE_HITS - 1, since), strike = bite * bump(BroodQueen.BITE_HITS - 2, BroodQueen.BITE_HITS, BroodQueen.BITE_HITS + 7, since);
			thorax.xRot += -0.25f * back + 0.22f * strike;
			body.z -= strike * 5;
			for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				chel[j].yRot += m * (0.55f * back - 0.25f * strike);
				fang[j].xRot += -0.9f * back + 0.6f * strike;
				femur[0][j].zRot += m * 0.5f * back;
			}

			// The tell: rearing up on her back legs, front legs raised high and open; a rattle (web), or fangs wide and dripping (acid).
			float up = Math.max(rear, spit * 0.6f);
			thorax.xRot -= 0.45f * up;
			body.y -= 5 * up;
			abdomen.xRot += 0.35f * up;
			abdomen.zRot += acid ? 0 : rear * Mth.sin(t * 2.6f) * 0.07f;
			for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				femur[0][j].zRot += m * 0.85f * up;
				hip[0][j].yRot += m * 0.35f * up;
				femur[1][j].zRot += m * 0.4f * up;
				tibia[0][j].zRot += m * 0.4f * up;
				femur[3][j].zRot -= m * 0.2f * up;
				chel[j].yRot += m * (acid ? 0.7f : 0.25f) * rear;
				fang[j].xRot -= (acid ? 1.0f : 0.4f) * rear;
			}
			// Spit: a snap forward from the rear.
			float snap = spit * bump(0, BroodQueen.SPIT_LEAVES, BroodQueen.SPIT_LEAVES + 6, since);
			thorax.xRot += 0.55f * snap;
			body.z -= 3 * snap;

			// Shriek: up and wide, every leg trembling, the abdomen pumping: the brood is called.
			float scream = shriek * bump(0, 6, 28, since);
			thorax.xRot -= 0.5f * scream;
			body.y -= 3 * scream;
			abdomen.xRot += scream * (0.2f + 0.08f * Mth.sin(t * 1.9f));
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				femur[i][j].zRot += m * scream * (0.35f + 0.08f * Mth.sin(t * 3.1f + i * 1.3f + j));
				chel[j].yRot += m * 0.4f * scream;
			}

			// Hanging from the roof: turned over, legs gathered close, swaying a little on the thread.
			float over = Math.max(hang, drop * (1 - ease(0, 7, since)));
			body.zRot += PI * over;
			body.xRot += Mth.sin(t * 0.08f) * 0.06f * hang;
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				femur[i][j].zRot -= m * 0.25f * hang;
				tibia[i][j].zRot -= m * 0.3f * hang;
			}
			// The drop: legs flung wide to land, then the crouch of the impact.
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				femur[i][j].zRot += m * 0.45f * drop * (1 - ease(6, 9, since));
				tibia[i][j].zRot += m * 0.35f * drop;
			}

			// Stunned on her back: belly up, the legs curling and kicking.
			body.zRot += PI * stun;
			body.y += 6 * stun;
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1, kick = Mth.sin(t * 0.9f + i * 1.7f + j * 2.3f);
				femur[i][j].zRot -= m * stun * (0.7f + 0.3f * kick);
				tibia[i][j].zRot -= m * stun * (0.9f + 0.25f * kick);
				tarsus[i][j].zRot -= m * stun * 0.5f;
			}

			// Hurt: a flinch through the whole body. Dying: the legs curl in under her, as a spider's do.
			thorax.zRot += s.hurt * 0.08f * Mth.sin(t * 2.4f);
			for (int i = 0; i < 4; i++) for (int j = 0; j < 2; j++) {
				float m = j == 0 ? 1 : -1;
				femur[i][j].zRot -= m * s.dead * 0.5f;
				tibia[i][j].zRot -= m * s.dead * 1.1f;
				tarsus[i][j].zRot -= m * s.dead * 0.8f;
			}
		}
	}

	// ---------------------------------------------------------------- an egg sac

	static final class Sac extends MoonMobModels.Rig {
		private final ModelPart base = part("base"), sac = part("sac");

		Sac(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, whole = s.w[0], burn = s.w[1], hatch = s.w[2];
			float big = s.b > 0 ? 1.55f : 1f;
			base.xScale = base.yScale = base.zScale = big;
			// Whole: a slow heave, as if the eggs inside are moving.
			float heave = 1 + 0.035f * Mth.sin(t * 0.09f) * whole;
			// Burning: it shrivels and blackens down to nothing.
			float shrink = 1 - 0.65f * burn * ease(0, 50, s.since);
			// Hatching: it bulges, jerks and splits.
			float bulge = 1 + 0.25f * hatch * ease(0, 18, s.since);
			sac.xScale = sac.zScale = heave * shrink * bulge;
			sac.yScale = heave * shrink * (1 + 0.1f * hatch);
			sac.zRot += hatch * 0.12f * Mth.sin(t * 2.2f);
			sac.xRot += hatch * 0.1f * Mth.sin(t * 1.7f);
		}
	}

	// ---------------------------------------------------------------- a cocooned villager

	static final class Cocoon extends MoonMobModels.Rig {
		private final ModelPart wrap = part("wrap"), face = part("face");
		private final ModelPart[] flap = pair("flap_%s");

		Cocoon(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, hanging = s.w[0], struggle = s.w[1], split = s.w[2];
			// Hanging: a slow turn on its thread. Struggling: it jerks, the face working at the tear.
			wrap.yRot += Mth.sin(t * 0.03f) * 0.15f * hanging;
			float jerk = Math.max(0, Mth.sin(t * 0.7f)) * Math.max(0, Mth.sin(t * 0.13f));
			wrap.zRot += struggle * 0.1f * jerk;
			wrap.xRot += struggle * 0.06f * Mth.sin(t * 1.1f);
			face.xRot -= struggle * 0.2f * jerk;
			// Split: the halves fall open and the wrap sags away.
			float open = split * ease(0, 12, s.since);
			for (int j = 0; j < 2; j++) flap[j].zRot += (j == 0 ? 1 : -1) * open * 1.2f;
			wrap.yScale = 1 - 0.85f * open;
			wrap.xScale = wrap.zScale = 1 + 0.3f * open;
		}
	}

	// ---------------------------------------------------------------- silk round a webbed player

	static final class Wrap extends MoonMobModels.Rig {
		private final ModelPart[] band = {part("band0"), part("band1"), part("band2"), part("band3"), part("band4")};

		Wrap(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			float t = s.ageInTicks, hold = s.a, shake = Math.min(1, s.b / 8f);
			// Bands fall away from the top down as the hold weakens; the silk shakes when it is struck.
			for (int i = 0; i < band.length; i++) {
				float gone = Mth.clamp((1 - hold) * 5 - (band.length - 1 - i), 0, 1);
				band[i].y += gone * 6;
				band[i].xScale = band[i].zScale = 1 + 0.25f * gone + 0.05f * shake * Mth.sin(t * 3 + i);
				band[i].yScale = 1 - 0.7f * gone;
				band[i].yRot += shake * 0.08f * Mth.sin(t * 2.7f + i);
			}
		}
	}

	// ---------------------------------------------------------------- the spit

	static final class Glob extends MoonMobModels.Rig {
		private final ModelPart ball = part("ball");

		Glob(ModelPart root) {
			super(root);
		}

		@Override
		public void setupAnim(MoonMobRenderer.State s) {
			super.setupAnim(s);
			ball.yRot += s.ageInTicks * 0.3f;
			ball.xRot += s.ageInTicks * 0.21f;
			float wob = 1 + 0.12f * Mth.sin(s.ageInTicks * 1.3f);
			ball.xScale = wob;
			ball.yScale = 2 - wob;
		}
	}
}
