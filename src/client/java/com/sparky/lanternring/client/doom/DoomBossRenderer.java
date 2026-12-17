package com.sparky.lanternring.client.doom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.client.ShaderGlow;
import com.sparky.lanternring.doom.DoomBoss;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * 🎭 DOOMGAME: the Doom boss, in the same suit model the players wear (DoomSuitModel's mesh: mask, hood, armour,
 * gauntlets, cape), a size up. Each move is told by a pose before it lands (DoomBoss): the arm drawn back for the
 * sweep, the hands together for the sphere, arms up for the storm and the slam, the backhand cocked; while it acts he
 * casts in the players' poses (DoomPoses). In the air (phase two) his legs hang and the cape streams.
 */
public class DoomBossRenderer extends HumanoidMobRenderer<DoomBoss, DoomBossRenderer.State, DoomBossRenderer.Model> {
	public static class State extends HumanoidRenderState {
		public int phase, move, tell, id;
	}

	public DoomBossRenderer(EntityRendererProvider.Context context) {
		super(context, new Model(DoomSuitModel.create().bakeRoot()), 0.6f);
		addLayer(new Eyes(this));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(DoomBoss boss, State state, float partial) {
		super.extractRenderState(boss, state, partial);
		state.phase = boss.phase();
		state.move = boss.move().ordinal();
		state.tell = boss.tell();
		state.id = boss.getId();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return DoomSuitModel.texture();
	}

	@Override
	protected void scale(State state, PoseStack poseStack) {
		poseStack.scale(1.12f, 1.12f, 1.12f);
	}

	public static class Model extends HumanoidModel<State> {
		private final ModelPart cape, hood;

		public Model(ModelPart root) {
			super(root);
			this.cape = root.getChild("body").getChild("doom_cape");
			this.hood = root.getChild("head").getChild("doom_hood");
			hat.visible = false;
		}

		@Override
		public void setupAnim(State s) {
			super.setupAnim(s);
			hat.visible = false;
			float walk = Math.min(1f, s.walkAnimationSpeed * 1.4f);
			cape.xRot = 0.1f + walk * 0.6f + Mth.sin(s.ageInTicks * 0.09f) * 0.05f + (s.phase == 2 ? 0.7f : 0f);
			if (s.phase == 2) {
				// Hovering: legs hang a little back, toes down.
				rightLeg.xRot = 0.25f + Mth.sin(s.ageInTicks * 0.1f) * 0.05f;
				leftLeg.xRot = 0.15f + Mth.sin(s.ageInTicks * 0.1f + 1) * 0.05f;
			}
			DoomBoss.Move m = DoomBoss.Move.values()[Mth.clamp(s.move, 0, DoomBoss.Move.values().length - 1)];
			if (s.tell > 0) {
				tell(m, s);
				return;
			}
			int[] c = DoomFx.casting(s.id);
			if (c != null) DoomPoses.cast(this, s, c[0], c[1] == 2 ? 1f : c[2] / 100f);
		}

		/** The wind-up poses. */
		private void tell(DoomBoss.Move m, State s) {
			float shake = Mth.sin(s.ageInTicks * 2.3f) * 0.04f;
			switch (m) {
				case SWEEP -> {
					DoomPoses.set(rightArm, 1f, -2.6f + shake, -0.6f, 0.3f);
					DoomPoses.set(leftArm, 1f, -0.4f, 0f, -0.3f);
				}
				case TWIN_RAKE, TWIN_CHASE -> {
					DoomPoses.set(rightArm, 1f, -2.5f + shake, -0.4f, 0.4f);
					DoomPoses.set(leftArm, 1f, -2.5f - shake, 0.4f, -0.4f);
				}
				case SPHERE, VOLLEY -> {
					DoomPoses.set(rightArm, 1f, -1.2f + shake, 0.55f, 0f);
					DoomPoses.set(leftArm, 1f, -1.2f - shake, -0.55f, 0f);
				}
				case STORM, NOVA_SLAM -> {
					DoomPoses.set(rightArm, 1f, -3.0f + shake, 0f, 0.35f);
					DoomPoses.set(leftArm, 1f, -3.0f - shake, 0f, -0.35f);
					body.xRot = -0.15f;
				}
				case BACKHAND -> {
					DoomPoses.set(rightArm, 1f, -1.2f, 1.1f, -0.9f);
					body.yRot = 0.5f;
				}
				default -> {
				}
			}
		}
	}

	/** His eyes and the suit's lit parts, always bright. */
	static class Eyes extends RenderLayer<State, Model> {
		Eyes(RenderLayerParent<State, Model> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, State state, float yRot, float xRot) {
			float a = state.tell > 0 ? 1f : 0.8f + 0.2f * Mth.sin(state.ageInTicks * 0.15f);
			collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.entityTranslucentEmissive(DoomSuitModel.glow()), ShaderGlow.light(),
					OverlayTexture.NO_OVERLAY, Math.round(a * 255) << 24 | 0xFFFFFF, null, 0);
		}
	}
}
