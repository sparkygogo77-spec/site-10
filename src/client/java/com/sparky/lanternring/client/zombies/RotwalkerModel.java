package com.sparky.lanternring.client.zombies;

import com.sparky.lanternring.zombies.Rotwalker;
import java.util.function.Function;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * 🧟 ZOMBIEMOD: the Rotwalker's moves on one rig (J, rule 68: one creature, many clips), each tier its own gait with the
 * stride tied to the ground it covers (feet never slide, rule 0e), and every state its own move (rule 0):
 * <ul>
 * <li>rise: climbs up out of the ground, clawing upward;</li>
 * <li>shamble: a dragged left leg, a sway and a lolling head; walk a/b/c: arms reaching at three heights; run: leaning
 * in, arms clawing ahead; sprint: bent low, arms swept back and pumping;</li>
 * <li>crawl (legs shot off): flat on its belly, pulling itself on with alternate arms;</li>
 * <li>tear: both hands on the boards, yanking back on each board; swipe: one arm slashes down and across;
 * climb: a knee high over the sill; idle: arms low, swaying, head tilting;</li>
 * <li>the jaw works all the time, wider on a swipe.</li>
 * </ul>
 */
public class RotwalkerModel extends EntityModel<RotwalkerRenderer.State> {
	private final Function<String, ModelPart> parts;
	private final ModelPart rig, body, head, jaw, armR, armL, legR, legL;

	public RotwalkerModel(ModelPart root) {
		super(root);
		parts = root.createPartLookup();
		rig = part("rig");
		body = part("body");
		head = part("head");
		jaw = part("jaw");
		armR = part("arm_right");
		armL = part("arm_left");
		legR = part("leg_right");
		legL = part("leg_left");
	}

	private ModelPart part(String name) {
		ModelPart p = parts.apply(name);
		return p != null ? p : new ModelPart(java.util.List.of(), java.util.Map.of());
	}

	@Override
	public void setupAnim(RotwalkerRenderer.State s) {
		super.setupAnim(s);
		float p = s.walkAnimationPos * 0.6662f, a = Math.min(1f, s.walkAnimationSpeed), age = s.ageInTicks;
		float seed = (s.idSeed % 17) * 0.37f;
		float swing = Mth.cos(p), swingB = Mth.cos(p + Mth.PI);
		head.yRot += s.yRot * Mth.DEG_TO_RAD * 0.5f;
		head.xRot += s.xRot * Mth.DEG_TO_RAD * 0.5f;
		// A twitch now and then, never the same on two of them.
		head.zRot += Mth.sin(age * 0.07f + seed) * 0.08f + (Mth.sin(age * 0.9f + seed * 3) > 0.97f ? 0.25f : 0f);
		jaw.xRot += 0.2f + Mth.sin(age * 0.18f + seed) * 0.15f;

		if (s.tier == 0) {
			crawl(p, a, age);
		} else switch (s.tier) {
			case 1 -> { // shamble: the left leg drags, the body sways, one arm hangs
				legR.xRot += swing * 0.75f * a;
				legL.xRot += swingB * 0.3f * a + 0.15f;
				body.zRot += Mth.sin(p) * 0.12f * a;
				body.xRot += 0.22f;
				armR.xRot += -1.15f + Mth.sin(p) * 0.12f;
				armL.xRot += -0.25f + swing * 0.2f * a;
				armL.zRot += 0.12f;
				head.zRot += 0.3f;
			}
			case 2 -> { // walk: arms reaching at their variant's height
				legR.xRot += swing * 1.05f * a;
				legL.xRot += swingB * 1.05f * a;
				body.xRot += 0.12f;
				float[] r = s.variant == 1 ? new float[] {-1.05f, -1.3f} : s.variant == 2 ? new float[] {-1.6f, -0.5f} : new float[] {-1.45f, -1.45f};
				armR.xRot += r[0] + swing * 0.12f * a;
				armL.xRot += r[1] + swingB * 0.12f * a;
				armR.zRot += 0.06f;
				armL.zRot -= 0.06f;
				if (s.variant == 2) head.zRot -= 0.25f;
			}
			case 3 -> { // run: leaning in, arms clawing ahead in turn
				legR.xRot += swing * 1.35f * a;
				legL.xRot += swingB * 1.35f * a;
				body.xRot += 0.35f;
				head.xRot -= 0.3f;
				armR.xRot += -1.65f + swingB * 0.5f * a;
				armL.xRot += -1.65f + swing * 0.5f * a;
				rig.y += Math.abs(Mth.sin(p)) * -0.8f * a;
			}
			default -> { // sprint and super-sprint: bent low, arms swept back and pumping
				legR.xRot += swing * 1.6f * a;
				legL.xRot += swingB * 1.6f * a;
				body.xRot += 0.6f;
				head.xRot -= 0.55f;
				armR.xRot += 0.55f + swingB * 1.1f * a;
				armL.xRot += 0.55f + swing * 1.1f * a;
				armR.zRot += 0.25f;
				armL.zRot -= 0.25f;
				rig.y += Math.abs(Mth.sin(p)) * -1.4f * a + 1.5f;
			}
		}

		switch (s.state) {
			case Rotwalker.RISE -> { // climbing up out of the ground, clawing at the air
				rig.y += (1f - s.risen) * 30f;
				armR.xRot = -2.7f + Mth.sin(age * 0.6f) * 0.4f;
				armL.xRot = -2.5f + Mth.sin(age * 0.6f + 1.4f) * 0.4f;
				body.xRot = 0.25f * (1f - s.risen);
			}
			case Rotwalker.TEAR -> { // hands on the boards, a hard yank back on each board
				float yank = s.sinceAction < 10 ? Mth.sin(s.sinceAction / 10f * Mth.PI) : 0f;
				float grip = Mth.sin(age * 0.35f + seed) * 0.15f;
				armR.xRot = -1.75f + yank * 0.9f + grip;
				armL.xRot = -1.7f + yank * 0.9f - grip;
				body.xRot = 0.15f - yank * 0.25f;
				legR.xRot = -0.25f;
				legL.xRot = 0.3f;
			}
			case Rotwalker.CLIMB -> { // a knee high over the sill, leaning through
				body.xRot = 0.5f;
				legR.xRot = -1.3f;
				legL.xRot = 0.35f;
				armR.xRot = -1.9f;
				armL.xRot = -1.6f;
			}
			case Rotwalker.IDLE -> { // arms low, swaying, head tilting
				armR.xRot = -0.35f + Mth.sin(age * 0.05f + seed) * 0.08f;
				armL.xRot = -0.2f + Mth.sin(age * 0.05f + seed + 1) * 0.08f;
				body.zRot += Mth.sin(age * 0.04f + seed) * 0.05f;
			}
			default -> {
			}
		}
		// The swipe: one arm slashes down and across, the body twists into it, the jaw gapes.
		if (s.state == Rotwalker.SWIPE || s.sinceAction < 8 && s.state != Rotwalker.TEAR) {
			float t = Mth.clamp(s.sinceAction / 8f, 0f, 1f);
			if (t < 1f) {
				armR.xRot = Mth.lerp(t, -2.7f, -0.2f);
				armR.zRot = Mth.lerp(t, 0.1f, -0.5f);
				body.yRot += Mth.sin(t * Mth.PI) * 0.45f;
				jaw.xRot += 0.35f;
			}
		}
	}

	/** Flat on its belly at hip height, legs trailing, pulling itself along with alternate arms. */
	private void crawl(float p, float a, float age) {
		body.xRot += 1.45f;
		legR.xRot += 1.45f + Mth.sin(age * 0.1f) * 0.05f;
		legL.xRot += 1.4f;
		legR.zRot += 0.1f;
		legL.zRot -= 0.14f;
		rig.y += 9.5f;
		head.xRot -= 1.25f;
		float pull = p * 1.6f;
		armR.xRot += -2.85f + Mth.sin(pull) * 0.55f * Math.max(0.3f, a);
		armL.xRot += -2.85f + Mth.sin(pull + Mth.PI) * 0.55f * Math.max(0.3f, a);
	}
}
