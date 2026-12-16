package com.sparky.lanternring.client.chips;

import com.mojang.blaze3d.vertex.PoseStack;
import com.sparky.lanternring.chips.FallingPiece;
import com.sparky.lanternring.chips.Inside;
import com.sparky.lanternring.client.CarvedRenderer;
import com.sparky.lanternring.wound.ChipGrid;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🧱 CHIPFALL: draws a {@link FallingPiece} exactly as the cut block it came from was drawn (the same cuboids, the block's
 * own faces outside, its inside on the cut faces), lit and tinted where it is now.
 */
public class PieceRenderer extends EntityRenderer<FallingPiece, PieceRenderer.State> {
	private static final Map<FallingPiece, List<float[]>> MESHES = new WeakHashMap<>();
	private static final Map<FallingPiece, ChipGrid> FOR = new WeakHashMap<>();

	public static class State extends EntityRenderState {
		List<float[]> faces;
		int tint = -1;
	}

	public PieceRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(FallingPiece e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		BlockState real = e.state();
		ChipGrid g = e.grid();
		List<float[]> faces = MESHES.get(e);
		if (faces == null || FOR.get(e) != g) {
			CarvedRenderer.Look look = CarvedRenderer.look(real);
			faces = CarvedRenderer.mesh(g, g.boxes(), look, CarvedRenderer.look(Inside.of(real)), Inside.own(real), 0x3F);
			MESHES.put(e, faces);
			FOR.put(e, g);
		}
		s.faces = faces;
		s.tint = ChipsClient.tint(real, BlockPos.containing(e.getX(), e.getY() + 0.5, e.getZ()));
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.faces == null) return;
		int light = s.lightCoords, tint = s.tint;
		List<float[]> faces = s.faces;
		pose.pushPose();
		pose.translate(-0.5, 0, -0.5);
		out.submitCustomGeometry(pose, CarvedRenderer.TYPE, (p, vc) -> {
			for (float[] f : faces) CarvedRenderer.put(p, vc, f, light, tint);
		});
		pose.popPose();
		super.submit(s, pose, out, camera);
	}
}
