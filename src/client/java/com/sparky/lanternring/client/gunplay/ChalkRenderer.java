package com.sparky.lanternring.client.gunplay;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.client.zombies.TexModel;
import com.sparky.lanternring.gunplay.WallChalk;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.Guns;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

/**
 * 🎯 GUNPLAY: the chalk wall gun. The gun's own boxes, pressed flat against the wall, drawn in its chalk picture (every face
 * outlined, a little hatching inside: tools/chalk_textures.py), so it reads as a chalk sketch of that very gun. Over it the same
 * chalk glows faintly and breathes; when the gun is bought it flares bright and settles over a second and a half (the shimmer).
 */
public final class ChalkRenderer implements BlockEntityRenderer<WallChalk.Chalk, ChalkRenderer.State> {
	public static final class State extends BlockEntityRenderState {
		String model;
		float turn, since, time;
		boolean rifle;
	}

	/** A chalk gun is wider than its block: keep drawing it when the block itself is off screen. */
	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(WallChalk.Chalk b, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(b, s, partial, camera, breaking);
		GunSpec g = Guns.byId(b.gun());
		s.model = g == null ? null : g.model;
		s.rifle = g != null && com.sparky.lanternring.gunbench.GunParts.rifle(g.id);
		Direction f = b.getBlockState().getValue(WallChalk.ChalkBlock.FACING);
		s.turn = -f.toYRot();
		long now = b.getLevel() == null ? 0 : b.getLevel().getGameTime();
		s.since = now - b.soldAt() + partial;
		s.time = now + partial;
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.model == null) return;
		TexModel m = TexModel.get(s.model);
		Identifier chalk = LanternRing.id("textures/ktm/" + s.model + "_chalk.png");
		if (Minecraft.getInstance().getResourceManager().getResource(chalk).isEmpty()) return;
		float[] b = m.bounds();
		float len = Math.max(0.01f, b[3] - b[0]), wide = s.rifle ? 3.0f : 2.2f, k = wide / len; // measured in game: about 1.6 blocks for a rifle, 1.15 for the rest
		// The shimmer: bright at once, back to a faint glow over 30 ticks, with a small swell.
		float shine = s.since < 30 ? 1 - s.since / 30f : 0, breathe = 0.5f + 0.5f * (float) Math.sin(s.time * 0.08);
		float swell = 1 + 0.04f * shine * (float) Math.sin(s.since * 0.9);
		pose.pushPose();
		pose.translate(0.5f, 0.5f, 0.5f);
		pose.rotateDegrees(Axis.YP, s.turn);
		pose.translate(0, 0, -0.468f);
		pose.scale(k * swell, k * swell, 0.03f);
		pose.translate(-(b[0] + b[3]) / 2, -(b[1] + b[4]) / 2, -b[5]);
		int light = Math.max(s.lightCoords & 0xFFFF, 6 << 4) | s.lightCoords & 0xFFFF0000;
		m.submitAs(pose, out, RenderTypes.entityCutout(chalk), null, light, OverlayTexture.NO_OVERLAY, 0xFFF4F2EA);
		// The faint glow, and the flare when it sells.
		int g = Math.min(255, Math.round(60 + 30 * breathe + 195 * shine));
		m.submitAs(pose, out, RenderTypes.eyes(chalk), null, 0xF000F0, OverlayTexture.NO_OVERLAY, 0xFF000000 | g << 16 | g << 8 | Math.round(g * 0.92f));
		pose.popPose();
	}

}
