package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.net.SlideSlamPayload;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * How a pin-kicked or slammed mob looks (Pass 442, REACTMAP's reactions; made in code for now): a humanoid folds back
 * (flat on the floor, or sat and leaning on a wall), a quadruped buckles onto its side and rolls over, a big body
 * rocks back a step, the rest are squashed flat; then each wobbles while dizzy. Drawn by LivingEntityRendererMixin.
 */
public final class ReactFx {
	/** {fold pitch, roll, squash, wobble, pivot height} worked out per frame. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "lanternring:react");
	/** Easing in and out, ticks; a quadruped's roll over after the pin. */
	private static final float IN = 3f, OUT = 6f, ROLL = 12f;

	private static final float[] NONE = new float[0];

	private record React(int reaction, int surface, int pin, int dizzy, long start) {
	}

	private static final Int2ObjectOpenHashMap<React> REACTS = new Int2ObjectOpenHashMap<>();

	private ReactFx() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (mc.level == null) {
				REACTS.clear();
				return;
			}
			long now = mc.level.getGameTime();
			REACTS.int2ObjectEntrySet().removeIf(e -> now - e.getValue().start() > Math.max(e.getValue().pin() + OUT + ROLL, e.getValue().dizzy()) + 2);
		});
	}

	static void react(int id, int reaction, int pin, int dizzy, int surface, long now) {
		REACTS.put(id, new React(reaction, surface, pin, dizzy, now));
	}

	/** Whether a reaction is showing on {@code id} (tests). */
	public static boolean showing(int id) {
		return REACTS.containsKey(id);
	}

	public static float[] extract(LivingEntity e, float partial) {
		React r = REACTS.get(e.getId());
		if (r == null) return NONE;
		float t = e.level().getGameTime() - r.start() + partial;
		float pin = Math.max(r.pin(), r.reaction() == SlideSlamPayload.R_ROCK ? 8 : 0);
		// How far into the pose: in over IN ticks, held, back out over OUT once the pin ends.
		float w = t < pin ? Mth.clamp(t / IN, 0f, 1f) : Mth.clamp(1f - (t - pin) / OUT, 0f, 1f);
		float fold = 0f, roll = 0f, squash = 0f;
		switch (r.reaction()) {
			case SlideSlamPayload.R_FOLD -> fold = r.surface() == SlideSlamPayload.WALL ? -35f * w : -80f * w;
			case SlideSlamPayload.R_ROLL -> {
				roll = 80f * w;
				// Then rolls on over and rights itself.
				if (t >= pin && t < pin + ROLL) roll = 80f + 280f * (t - pin) / ROLL;
			}
			case SlideSlamPayload.R_ROCK -> fold = -14f * Mth.sin(Mth.clamp(t / pin, 0f, 1f) * Mth.PI);
			case SlideSlamPayload.R_FLAT -> squash = 0.55f * w;
			default -> {
			}
		}
		float wobble = t > pin && t < r.dizzy() ? 9f * Mth.sin(t * 0.7f) * Mth.clamp((r.dizzy() - t) / 6f, 0f, 1f) : 0f;
		if (fold == 0f && roll == 0f && squash == 0f && wobble == 0f) return NONE;
		return new float[] {fold, roll, squash, wobble};
	}

	/** After vanilla's turns: fold back about the feet, roll about the middle, squash, wobble. */
	public static void rotate(LivingEntityRenderState state, PoseStack poseStack) {
		float[] r = state.getDataOrDefault(KEY, NONE);
		if (r.length < 4) return;
		float mid = state.boundingBoxHeight / 2;
		if (r[0] != 0f) poseStack.rotateDegrees(Axis.XP, r[0]);
		if (r[1] != 0f) {
			poseStack.translate(0, mid * 0.5f, 0);
			poseStack.rotateDegrees(Axis.ZP, r[1]);
			poseStack.translate(0, -mid * 0.5f, 0);
		}
		if (r[2] != 0f) poseStack.scale(1f + r[2] * 0.4f, 1f - r[2], 1f + r[2] * 0.4f);
		if (r[3] != 0f) {
			poseStack.translate(0, mid, 0);
			poseStack.rotateDegrees(Axis.ZP, r[3]);
			poseStack.translate(0, -mid, 0);
		}
	}
}
