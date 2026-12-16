package com.sparky.lanternring.client.doom;

import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.util.Mth;

/**
 * 🎭 DOOMGAME: how Doom casts, seen in third person by everyone (players in the suit and the boss alike):
 * <ul>
 * <li>Gauntlet: the right arm straight out along the aim, the left braced back.</li>
 * <li>Twin: both arms out along the aim, a hand's width apart (the beams land side by side).</li>
 * <li>Sphere: both hands together in front of the chest, rising as the ball grows.</li>
 * <li>Nova: arms spread low and wide, opening further as it gathers.</li>
 * </ul>
 */
public final class DoomPoses {
	private DoomPoses() {
	}

	/** A player's pose from what the server says they are casting. */
	public static void pose(HumanoidModel<?> model, HumanoidRenderState state, int entity) {
		int[] c = DoomFx.casting(entity);
		if (c == null) return;
		cast(model, state, c[0], c[1] == 2 ? 1f : c[2] / 100f);
	}

	/** power: 0 gauntlet, 1 twin, 2 sphere, 3 nova. k: how far into the pose (0-1). */
	public static void cast(HumanoidModel<?> model, HumanoidRenderState state, int power, float k) {
		k = Mth.clamp(k * 1.6f, 0f, 1f);
		float aim = -Mth.HALF_PI + state.xRot * Mth.DEG_TO_RAD;
		float head = model.head.yRot;
		switch (power) {
			case 0 -> {
				set(model.rightArm, k, aim, head, 0f);
				set(model.leftArm, k * 0.6f, 0.35f, 0f, -0.25f);
			}
			case 1 -> {
				set(model.rightArm, k, aim, head - 0.08f, 0f);
				set(model.leftArm, k, aim, head + 0.08f, 0f);
			}
			case 2 -> {
				float up = aim * 0.75f - 0.2f * k;
				set(model.rightArm, k, up, head + 0.45f, 0f);
				set(model.leftArm, k, up, head - 0.45f, 0f);
			}
			default -> {
				set(model.rightArm, k, -0.25f, 0f, 0.5f + 0.9f * k);
				set(model.leftArm, k, -0.25f, 0f, -(0.5f + 0.9f * k));
			}
		}
	}

	static void set(ModelPart arm, float k, float x, float y, float z) {
		arm.xRot = Mth.lerp(k, arm.xRot, x);
		arm.yRot = Mth.lerp(k, arm.yRot, y);
		arm.zRot = Mth.lerp(k, arm.zRot, z);
	}
}
