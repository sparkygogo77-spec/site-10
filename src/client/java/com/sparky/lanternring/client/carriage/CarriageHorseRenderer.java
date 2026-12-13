package com.sparky.lanternring.client.carriage;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.carriage.CarriageHorse;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.util.Mth;

/** The carriage horse: the cube rig, its gait by how fast the ground goes by (see CarriageHorse.animate). */
public class CarriageHorseRenderer extends EntityRenderer<CarriageHorse, CarriageHorseRenderer.State> implements com.sparky.lanternring.client.wound.Carved {
	public static class State extends EntityRenderState {
		float bodyRot;
		boolean hurt;
		float[][] pose;
		com.sparky.lanternring.client.wound.BodyHoles.Hurt wounds;
	}

	private final CubeRig rig = CubeRig.get("carriage_horse");
	private final int neck = rig.bone("neck"), head = rig.bone("head");

	public CarriageHorseRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.9f;
	}

	@Override
	public java.util.List<Placed> placed(EntityRenderState s) {
		return rig.placed(((State) s).pose);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(CarriageHorse h, State s, float partial) {
		super.extractRenderState(h, s, partial);
		s.bodyRot = Mth.rotLerp(partial, h.yBodyRotO, h.yBodyRot);
		s.hurt = h.hurtTime > 0 || h.deathTime > 0;
		s.pose = rig.pose(h.moves, partial);
		s.wounds = com.sparky.lanternring.client.wound.BodyHoles.of(h, partial);
		com.sparky.lanternring.client.wound.BeastGait.horse(rig, s.pose, s.wounds);
		if (!h.isHitched() && h.deathTime == 0) {
			// Loose, it looks about.
			float look = Mth.clamp(Mth.wrapDegrees(Mth.rotLerp(partial, h.yHeadRotO, h.yHeadRot) - s.bodyRot), -60, 60);
			s.pose[neck][1] += look * 0.55f;
			s.pose[head][1] += look * 0.35f;
		}
	}

	@Override
	public void submit(State s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.rotateDegrees(Axis.YP, 180 - s.bodyRot);
		rig.render(stack, collector, s.pose, s.lightCoords, CubeRig.overlay(s.hurt));
		if (s.wounds != null) com.sparky.lanternring.client.wound.BodyHoles.submit(stack, collector, rig.placed(s.pose), s.wounds, s.lightCoords);
		stack.popPose();
		super.submit(s, stack, collector, camera);
	}
}
