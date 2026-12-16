package com.sparky.lanternring.client.toolkit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.toolkit.ThrownAxe;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;

/** 🪚 TOOLKIT: a thrown axe, its own item model turning end over end along its flight, still at the angle it bit in. */
public class ThrownAxeRenderer extends EntityRenderer<ThrownAxe, ThrownAxeRenderer.State> {
	public static class State extends EntityRenderState {
		final ItemStackRenderState item = new ItemStackRenderState();
		float yaw, pitch, turn;
		boolean in;
	}

	public ThrownAxeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ThrownAxe e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		Minecraft mc = Minecraft.getInstance();
		mc.getItemModelResolver().updateForTopItem(s.item, e.axe(), ItemDisplayContext.FIXED, e.level(), null, e.getId());
		s.yaw = Mth.rotLerp(partial, e.yRotO, e.getYRot());
		s.pitch = Mth.lerp(partial, e.xRotO, e.getXRot());
		s.turn = e.turn(partial);
		s.in = e.bitIn();
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(0, 0.25, 0);
		// Its flight line along +X, the blade turning forward over in the X-Y plane (the flat axe's own plane).
		pose.rotateDegrees(Axis.YP, s.yaw - 90f);
		pose.rotateDegrees(Axis.ZP, s.pitch);
		pose.rotateDegrees(Axis.ZP, -s.turn);
		// The axe's middle on the turning point; the head out on the rim, as a real one spins about its weight.
		pose.translate(-0.08, 0.05, 0);
		pose.scale(1.1f, 1.1f, 1.1f);
		s.item.submit(pose, out, s.lightCoords, OverlayTexture.NO_OVERLAY, s.outlineColor);
		pose.popPose();
		super.submit(s, pose, out, camera);
	}
}
