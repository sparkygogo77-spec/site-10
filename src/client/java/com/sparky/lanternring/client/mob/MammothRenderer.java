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
public class MammothRenderer extends EntityRenderer<Mammoth, MammothRenderer.State> {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");
	private static final String[] CLIPS = {"mammoth_idle", "mammoth_walk", "mammoth_charge", "mammoth_trumpet", "mammoth_tusk_swing", "mammoth_death"};
	private static final boolean[] LOOPS = {true, true, true, false, false, false};
	private static LmobModel[] models;

	public static class State extends LivingEntityRenderState {
		int variant, clip = -1, fromClip = -1;
		float time, fromTime, blend;
	}

	public MammothRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 2.2f;
		if (models == null) {
			models = new LmobModel[3];
			for (int v = 0; v < 3; v++) {
				models[v] = LmobModel.load("/assets/lanternring/lmob/mammoth_t" + new int[] {1, 3, 4}[v] + ".lmob");
				for (int c = 0; c < CLIPS.length; c++) {
					int i = models[v].clipIndex(CLIPS[c]);
					if (i >= 0) models[v].clips[i].loop = LOOPS[c];
				}
			}
		}
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Mammoth m, State s, float partial) {
		super.extractRenderState(m, s, partial);
		s.bodyRot = Mth.rotLerp(partial, m.yBodyRotO, m.yBodyRot);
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
		model.pose(a, s.time, b, s.fromTime, b == null ? 0 : 1f - s.blend);
		RenderType type = RenderTypes.entityCutout(WHITE);
		int light = s.lightCoords;
		collector.submitCustomGeometry(pose, type, (p, vc) -> model.draw(p, vc, light, 1f));
		pose.popPose();
		super.submit(s, pose, collector, camera);
	}
}
