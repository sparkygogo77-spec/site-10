package com.sparky.lanternring.client.zombies;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.client.wound.RigWounds;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.wound.Wounds;
import com.sparky.lanternring.zombies.Rotwalker;
import com.sparky.lanternring.zombies.RotwalkerMoves;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;

/**
 * 🧟 The Rotwalker drawn as J's zombie models (zm_cinder and its three mixes) with their own clips, each move faded into the
 * next ({@link RotwalkerMoves}, the same on the server), and 🩸 its wounds on it ({@link RigWounds}).
 */
public class RotwalkerRenderer extends EntityRenderer<Rotwalker, RotwalkerRenderer.State> {
	public static class State extends EntityRenderState {
		public TexModel model;
		public Rig.Play play;
		public Rig.Mod mod;
		public Wounds wounds = Wounds.NONE;
		public float bodyRot, scale = 1;
		public boolean hurt;
	}

	public RotwalkerRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.45f;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Rotwalker z, State s, float partial) {
		super.extractRenderState(z, s, partial);
		s.model = TexModel.get(RotwalkerMoves.LOOKS[Math.floorMod(z.look(), RotwalkerMoves.LOOKS.length)]);
		s.play = z.moves().play(z, partial);
		s.wounds = Wounds.of(z);
		s.mod = RigWounds.flinching(z.getId(), z.tickCount + partial, s.model.rig, z.moves().mod(z, partial));
		s.bodyRot = Mth.rotLerp(partial, z.yBodyRotO, z.yBodyRot);
		s.scale = z.getScale();
		s.hurt = z.hurtTime > 0 && z.deathTime == 0;
	}

	@Override
	public void submit(State s, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		if (s.model != null && !s.isInvisible) {
			stack.pushPose();
			stack.rotateDegrees(Axis.YP, 180 - s.bodyRot);
			stack.scale(s.scale, s.scale, s.scale);
			int overlay = OverlayTexture.pack(OverlayTexture.u(0), OverlayTexture.v(s.hurt));
			s.model.submit(stack, collector, s.play, s.mod, RigWounds.skin(s.model, s.wounds), s.lightCoords, overlay, 0xFFFFFFFF);
			RigWounds.submit(stack, collector, s.model, s.play, s.mod, s.wounds, s.lightCoords);
			stack.popPose();
		}
		super.submit(s, stack, collector, camera);
	}
}
