package com.sparky.lanternring.client.doom;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.ShaderGlow;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/** 🎭 DOOMGAME: the suit on every player who wears the mask, as everyone sees it (third person, and in mirrors of F5). */
public class DoomSuitLayer extends RenderLayer<AvatarRenderState, PlayerModel> {
	public static final Identifier GLOW = LanternRing.id("textures/entity/doom/suit_glow.png");
	private final DoomSuitModel model = new DoomSuitModel(DoomSuitModel.create().bakeRoot());

	public DoomSuitLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent) {
		super(parent);
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible || DoomClient.spread(state.id, state.ageInTicks) <= 0f) return;
		collector.submitModel(model, state, poseStack, RenderTypes.entityCutout(DoomSuitModel.texture()), light, OverlayTexture.NO_OVERLAY, -1, null, 0);
		// The eyes, lit: a slow breath, brighter while he casts.
		float a = 0.75f + 0.25f * Mth.sin(state.ageInTicks * 0.12f);
		if (DoomFx.castingPhase(state.id) > 0) a = 1f;
		collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucentEmissive(DoomSuitModel.glow()), ShaderGlow.light(), OverlayTexture.NO_OVERLAY,
				Math.round(a * 255) << 24 | 0xFFFFFF, null, 0);
	}
}
