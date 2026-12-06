package com.sparky.lanternring.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;

/**
 * Third person, Pass 442: the slide (lead leg out, the other tucked, arms back for balance) and the feet-first
 * landings: three-point on the floor (one knee down, a hand to the ground, the other arm out), crouched on a wall
 * (both knees up to it, arms out) and hanging under a ceiling (arms up, knees tucked). Made in code for now:
 * 🎞 WEBPOSES' Blender takes replace them.
 */
public final class SlideSlamPoses {
	private SlideSlamPoses() {
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		long[] p = SlideSlamClient.pose(state.id);
		if (p == null) return;
		SlideSlamClient.Pose pose = SlideSlamClient.Pose.values()[(int) p[0]];
		float age = mc.level.getGameTime() - p[1] + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float w;
		if (pose == SlideSlamClient.Pose.SLIDE) {
			w = Mth.clamp(age / 3f, 0f, 1f);
		} else {
			// In fast, held, then eased back out.
			float n = SlideSlamClient.POSE_TICKS;
			w = age < 2f ? age / 2f : Mth.clamp((n - age) / 5f, 0f, 1f);
		}
		if (w <= 0f) return;
		float[] t = switch (pose) {
			// rightArm x, z, leftArm x, z, rightLeg x, leftLeg x, head x
			case SLIDE -> new float[] {0.6f, 0.9f, 0.6f, -0.9f, -1.4f, -0.2f, 0.35f};
			case FLOOR -> new float[] {-0.35f, 0.25f, 0.5f, -1.2f, -1.5f, 0.9f, 0.25f};
			case WALL -> new float[] {-0.4f, 1.1f, -0.4f, -1.1f, -1.7f, -1.7f, -0.2f};
			case CEILING -> new float[] {-3.0f, 0.2f, -3.0f, -0.2f, -1.2f, -1.3f, -0.4f};
			default -> null;
		};
		if (t == null) return;
		model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, t[0]);
		model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, t[1]);
		model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, t[2]);
		model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, t[3]);
		model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, t[4]);
		model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, t[5]);
		model.head.xRot = Mth.lerp(w, model.head.xRot, t[6]);
	}
}
