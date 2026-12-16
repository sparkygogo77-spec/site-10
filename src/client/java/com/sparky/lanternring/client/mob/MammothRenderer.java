package com.sparky.lanternring.client.mob;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.mob.Mammoth;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import com.mojang.math.Axis;

/** Draws the mammoth from its packed Builder model: three looks (steppe, scarred, snow), six clips. */
public class MammothRenderer extends EntityRenderer<Mammoth, MammothRenderer.State> implements com.sparky.lanternring.client.wound.Carved {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");
	private static final String[] CLIPS = {"mammoth_idle", "mammoth_walk", "mammoth_charge", "mammoth_trumpet", "mammoth_tusk_swing", "mammoth_death"};
	private static final boolean[] LOOPS = {true, true, true, false, false, false};
	private static LmobModel[] models;

	public static class State extends LivingEntityRenderState {
		int variant, clip = -1, fromClip = -1;
		float time, fromTime, blend;
		com.sparky.lanternring.client.wound.BodyHoles.Hurt hurt;
	}

	public MammothRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 2.2f;
		if (models == null) load("", 1 / 2.6f, 1.12f, 0.97f, 0.82f, 1.05f, 6);
	}

	/** The model files used: assets/lanternring/lmob/mammoth_t<n><fileSuffix>.lmob. */
	private static float tint = 1f;
	private static int minLight;

	/**
	 * Loads the three looks again with a colour treatment; the game calls it once with the defaults, and the
	 * MODMOBS2 take pictures call it for each take (file suffix, encode exponent, colour multipliers, brightness, light floor).
	 */
	public static void load(String fileSuffix, float exponent, float mulR, float mulG, float mulB, float brightness, int lightFloor) {
		LmobModel[] fresh = new LmobModel[3];
		for (int v = 0; v < 3; v++) {
			// MODPOLISH: the steppe look is the polished r3 J rated 6 (texpolish-mammoth-1), with its own hurt and death clips.
			String file = v == 0 && fileSuffix.isEmpty() ? "mammoth_r3" : "mammoth_t" + new int[] {1, 3, 4}[v] + fileSuffix;
			fresh[v] = LmobModel.load("/assets/lanternring/lmob/" + file + ".lmob");
			// The snow look (variant 2) keeps its frost white: the warm multiplier is for the two brown looks only.
			fresh[v].style(exponent, v == 2 ? 1f : mulR, v == 2 ? 1f : mulG, v == 2 ? 1f : mulB);
			for (int c = 0; c < CLIPS.length; c++) {
				int i = fresh[v].clipIndex(CLIPS[c]);
				if (i >= 0) fresh[v].clips[i].loop = LOOPS[c];
			}
		}
		tint = brightness;
		minLight = lightFloor;
		models = fresh;
	}

	/** 🌬 FEEL: how long one loop of clip {@code clip} (Mammoth.C_*) lasts, in clip seconds; 0 before the models load. */
	public static float clipDuration(int clip) {
		LmobModel[] m = models;
		if (m == null || clip < 0 || clip >= CLIPS.length) return 0f;
		int i = m[0].clipIndex(CLIPS[clip]);
		return i < 0 ? 0f : m[0].clips[i].duration;
	}

	private static void posed(LmobModel model, State s) {
		LmobModel.Clip a = s.clip >= 0 ? model.clips[Math.max(0, model.clipIndex(CLIPS[s.clip]))] : null;
		LmobModel.Clip b = s.fromClip >= 0 ? model.clips[Math.max(0, model.clipIndex(CLIPS[s.fromClip]))] : null;
		model.bend(com.sparky.lanternring.client.wound.BeastGait.mammoth(s.hurt));
		model.pose(a, s.time, b, s.fromTime, b == null ? 0 : 1f - s.blend);
	}

	@Override
	public java.util.List<Placed> placed(net.minecraft.client.renderer.entity.state.EntityRenderState state) {
		State s = (State) state;
		posed(models[s.variant], s);
		return models[s.variant].placed();
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Mammoth m, State s, float partial) {
		super.extractRenderState(m, s, partial);
		s.bodyRot = Mth.rotLerp(partial, m.yBodyRotO, m.yBodyRot);
		s.hurt = com.sparky.lanternring.client.wound.BodyHoles.of(m, partial);
		s.variant = Mth.clamp(m.variant(), 0, 2);
		s.clip = m.clip;
		s.fromClip = m.fromClip;
		s.time = Mth.lerp(partial, m.prevClipTime, m.clipTime);
		s.fromTime = m.fromTime;
		s.blend = m.fade > 0 ? 1f - m.fade / 0.3f : 1f;
	}

	@Override
	protected AABB getBoundingBoxForCulling(Mammoth m, float partialTicks) {
		return m.getBoundingBox().inflate(5, 1, 5);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		LmobModel model = models[s.variant];
		pose.pushPose();
		pose.rotateDegrees(Axis.YP, -s.bodyRot);
		LmobModel.Clip a = s.clip >= 0 ? model.clips[Math.max(0, model.clipIndex(CLIPS[s.clip]))] : null;
		LmobModel.Clip b = s.fromClip >= 0 ? model.clips[Math.max(0, model.clipIndex(CLIPS[s.fromClip]))] : null;
		RenderType type = RenderTypes.entityCutout(WHITE);
		// A light floor keeps the front of the mammoth from going black in shade (block light 0-15, sky untouched).
		int packed = s.lightCoords;
		int light = minLight <= 0 ? packed : (Math.max((packed >> 4) & 15, minLight) << 4) | (packed & ~(15 << 4));
		float bright = tint, time = s.time, fromTime = s.fromTime, blend = b == null ? 0 : 1f - s.blend;
		// 1.428 is the projection's scale at a 70 degree field of view.
		int level = LmobModel.level(Math.sqrt(s.distanceToCameraSq), Math.max(1f, Math.abs(camera.projectionMatrix.m11()) / 1.428f));
		// Posed as it is drawn, not before: every mammoth of one look shares this model, so posing early gave them all the last one's pose.
		var gait = com.sparky.lanternring.client.wound.BeastGait.mammoth(s.hurt);
		collector.submitCustomGeometry(pose, type, (p, vc) -> {
			model.bend(gait);
			model.pose(a, time, b, fromTime, blend);
			model.draw(p, vc, light, bright, level);
		});
		if (s.hurt != null) {
			pose.pushPose();
			pose.rotateDegrees(Axis.YP, 180);
			com.sparky.lanternring.client.wound.BodyHoles.submit(pose, collector, placed(s), s.hurt, light);
			pose.popPose();
		}
		pose.popPose();
		super.submit(s, pose, collector, camera);
	}
}
