package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Third person, Pass 442/444: the slide and the feet-first landings: three-point on the floor (one knee down, a hand to
 * the ground, the other arm out), crouched on a wall (both knees up to it, arms out) and hanging under a ceiling (arms
 * up, knees tucked). Made in code for now: 🎞 WEBPOSES' Blender takes replace them.
 * <p>
 * Pass 444 (J, 6 Dec: "the animation in 3rd person needs a lot of work"): a real slide. The whole body leans back about
 * the hips and drops low (RenderStateDataKey {@link #KEY} and {@link #rotate}), the lead leg straight out ahead along the
 * ground, the other folded under and out, the trailing hand down by the ground behind, the other arm forward for
 * balance, the head held level against the lean; the crouch is undone so it does not hunch forward. Eased in over 3
 * ticks and out over 4, and drawn on other players too (SlideSlamPayload SLIDE_ON / SLIDE_OFF).
 */
public final class SlideSlamPoses {
	/** How far the slide leans the body back (degrees) and how far it drops the hips (blocks). */
	public static final float LEAN = 55f, DROP = 0.36f, HIP = 0.75f;
	/** The slide's weight (0-1) per drawn entity, and the local player's step-down catch-up (blocks). */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "lanternring:slide");
	private static final float[] NONE = {0f, 0f};

	private SlideSlamPoses() {
	}

	/** The slide's weight on entity {@code id}: eased in, held, eased out. */
	public static float slideWeight(int id, float partial) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return 0f;
		long[] p = SlideSlamClient.pose(id);
		if (p == null || p[0] != SlideSlamClient.Pose.SLIDE.ordinal()) return 0f;
		float now = mc.level.getGameTime() + partial;
		float in = Mth.clamp((now - p[1]) / 3f, 0f, 1f);
		float out = p.length > 2 && p[2] >= 0 ? Mth.clamp(1f - (now - p[2]) / 4f, 0f, 1f) : 1f;
		float w = Math.min(in, out);
		return w * w * (3f - 2f * w);
	}

	/** LivingEntityRenderer.extractRenderState: the slide weight for {@code e}. */
	public static float[] extract(LivingEntity e, float partial) {
		float w = slideWeight(e.getId(), partial);
		double lift = SlideSlamClient.bodyLift(e.getId(), partial);
		return w <= 0f && lift == 0 ? NONE : new float[] {w, (float) lift};
	}

	/** LivingEntityRenderer.setupRotations: lean the whole body back about the hips and drop it low. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		float[] s = state.getDataOrDefault(KEY, NONE);
		if (s[1] != 0f) poseStack.translate(0f, s[1], 0f);
		float w = s[0];
		if (w <= 0f) return;
		poseStack.translate(0f, HIP - DROP * w, 0f);
		poseStack.rotateDegrees(Axis.XP, LEAN * w);
		poseStack.translate(0f, -HIP, 0f);
	}

	/** PlayerModel.setupAnim, before vanilla: a sliding player is not drawn hunched in a crouch. */
	public static void unCrouch(AvatarRenderState state) {
		if (state.isCrouching && state.getDataOrDefault(KEY, NONE)[0] > 0.3f) state.isCrouching = false;
	}

	public static void pose(PlayerModel model, AvatarRenderState state) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) return;
		long[] p = SlideSlamClient.pose(state.id);
		if (p == null) return;
		SlideSlamClient.Pose pose = SlideSlamClient.Pose.values()[(int) p[0]];
		float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		if (pose == SlideSlamClient.Pose.SLIDE) {
			slide(model, slideWeight(state.id, partial));
			return;
		}
		float age = mc.level.getGameTime() - p[1] + partial;
		// In fast, held, then eased back out.
		float n = SlideSlamClient.POSE_TICKS;
		float w = age < 2f ? age / 2f : Mth.clamp((n - age) / 5f, 0f, 1f);
		if (w <= 0f) return;
		float[] t = switch (pose) {
			// rightArm x, z, leftArm x, z, rightLeg x, leftLeg x, head x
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

	/**
	 * The limbs, relative to a body leaning back {@link #LEAN}: right leg 25 degrees ahead of the body (near flat along
	 * the ground in the world), left leg tucked and splayed, left hand back and out to the ground, right arm forward.
	 */
	private static void slide(PlayerModel model, float w) {
		if (w <= 0f) return;
		model.rightLeg.xRot = Mth.lerp(w, model.rightLeg.xRot, -0.45f);
		model.rightLeg.yRot = Mth.lerp(w, model.rightLeg.yRot, 0.1f);
		model.rightLeg.zRot = Mth.lerp(w, model.rightLeg.zRot, 0.05f);
		model.leftLeg.xRot = Mth.lerp(w, model.leftLeg.xRot, 0.2f);
		model.leftLeg.yRot = Mth.lerp(w, model.leftLeg.yRot, -0.2f);
		model.leftLeg.zRot = Mth.lerp(w, model.leftLeg.zRot, -0.35f);
		model.leftArm.xRot = Mth.lerp(w, model.leftArm.xRot, 1.25f);
		model.leftArm.yRot = Mth.lerp(w, model.leftArm.yRot, 0f);
		model.leftArm.zRot = Mth.lerp(w, model.leftArm.zRot, -0.7f);
		model.rightArm.xRot = Mth.lerp(w, model.rightArm.xRot, -0.95f);
		model.rightArm.yRot = Mth.lerp(w, model.rightArm.yRot, -0.15f);
		model.rightArm.zRot = Mth.lerp(w, model.rightArm.zRot, 0.35f);
		model.body.xRot = Mth.lerp(w, model.body.xRot, 0f);
		// Head held level against the lean (it still follows where you look).
		model.head.xRot = model.head.xRot + w * (LEAN * 0.85f) * ((float) Math.PI / 180f);
	}
}
