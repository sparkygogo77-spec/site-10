package com.sparky.lanternring.client.sea;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.sea.SeaCreature;
import com.sparky.lanternring.sea.SeaKind;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/** Draws every animal of the deep from its packed cubes, turned, pitched and leaning into its turns. */
public class SeaCreatureRenderer extends EntityRenderer<SeaCreature, SeaCreatureRenderer.State> {
	private static final Identifier WHITE = LanternRing.id("textures/entity/mob_white.png");
	private static final Map<String, VoxModel> MODELS = new HashMap<>();

	public static class State extends LivingEntityRenderState {
		SeaKind kind = SeaKind.MANTA;
		String clip = "", from = "";
		float time, fromTime, keep, roll, pitch, dead;
	}

	public SeaCreatureRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	/** Loaded the first time one of them is seen. */
	public static VoxModel model(SeaKind k) {
		return MODELS.computeIfAbsent(k.model, VoxModel::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SeaCreature c, State s, float partial) {
		super.extractRenderState(c, s, partial);
		s.kind = c.kind;
		s.bodyRot = Mth.rotLerp(partial, c.yRotO, c.getYRot());
		s.clip = c.clip;
		s.from = c.fromClip;
		s.time = Mth.lerp(partial, Math.min(c.prevClipTime, c.clipTime), c.clipTime);
		s.fromTime = c.fromTime;
		s.keep = c.fade;
		s.roll = Mth.lerp(partial, c.rollO, c.roll);
		s.pitch = Mth.lerp(partial, c.pitchO, c.pitch);
		s.dead = c.deathTime > 0 ? (c.deathTime + partial) / c.kind.deathTicks() : 0;
		s.hasRedOverlay = c.hurtTime > 0 && c.deathTime == 0;
	}

	@Override
	protected AABB getBoundingBoxForCulling(SeaCreature c, float partial) {
		return c.getBoundingBox().inflate(c.kind.reach * 2.2 + c.kind.width * 1.5 + 1, c.kind.height * 0.7 + 1, c.kind.reach * 2.2 + c.kind.width * 1.5 + 1);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		VoxModel model = model(s.kind);
		boolean stands = s.kind.crawls || s.kind == SeaKind.LIONS_MANE;
		pose.pushPose();
		if (!stands) pose.translate(0, s.kind.height * 0.5f, 0);
		pose.rotateDegrees(Axis.YP, -s.bodyRot);
		if (!stands) {
			pose.rotateDegrees(Axis.XP, s.pitch);
			pose.rotateDegrees(Axis.ZP, s.roll);
		}
		if (s.dead > 0 && !model.has("death")) {   // no clip of its own for this: it goes over and settles
			pose.rotateDegrees(Axis.ZP, 88 * Mth.sin(Math.min(1, s.dead * 1.3f) * 1.57f));
		}
		pose.scale(s.kind.size, s.kind.size, s.kind.size);
		float zoom = Math.max(1f, Math.abs(camera.projectionMatrix.m11()) / 1.428f);
		int level = model.level(Math.sqrt(s.distanceToCameraSq), zoom, Math.max(s.kind.width, s.kind.height) / 4f);
		int light = s.lightCoords, overlay = VoxModel.overlay(s.hasRedOverlay), tint = s.kind == SeaKind.VENT_CRAB ? 0xFFF0E4 : 0xFFFFFF;
		collector.submitCustomGeometry(pose, RenderTypes.entityCutout(WHITE), (p, vc) -> {
			model.pose(s.clip, s.time, s.from, s.fromTime, s.keep);
			model.draw(p, vc, light, overlay, tint, level);
		});
		pose.popPose();
		super.submit(s, pose, collector, camera);
	}
}
