package com.sparky.lanternring.client.gunplay;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.gunplay.Grenade;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import com.mojang.math.Axis;

/**
 * 🎯 GUNPLAY: a thrown grenade, J's blocky model of its kind, half again its real size so it reads in the air; it tumbles as it
 * flies and lies still when it stops. A sticky bomb's light blinks faster as it is about to go.
 */
public class GrenadeRenderer extends EntityRenderer<Grenade, GrenadeRenderer.State> {
	private static final String[] MODELS = {"nade_frag", "nade_smoke", "nade_flash", "nade_sticky"};

	public static class State extends EntityRenderState {
		int kind, left;
		boolean stuck;
		float spin, yaw;
	}

	public GrenadeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Grenade e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.kind = Math.clamp(e.kind(), 0, 3);
		s.left = e.left();
		s.stuck = e.stuck();
		s.spin = e.spinO + (e.spin - e.spinO) * partial;
		s.yaw = e.getId() * 47 % 360;
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0, 0.08f, 0);
		pose.rotateDegrees(Axis.YP, s.yaw);
		pose.rotateDegrees(Axis.XP, s.spin);
		pose.scale(1.5f, 1.5f, 1.5f);
		int tint = 0xFFFFFFFF;
		if (s.kind == Grenade.STICKY && s.stuck) {
			// Blinks: once a second at first, every other tick at the end.
			int period = Math.max(2, s.left / 5);
			if (s.left % period < period / 2) tint = 0xFFFFB0B0;
		}
		TexModel.get(MODELS[s.kind]).submit(pose, out, null, s.lightCoords, OverlayTexture.NO_OVERLAY, tint);
		pose.popPose();
		super.submit(s, pose, out, camera);
	}
}
