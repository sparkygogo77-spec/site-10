package com.sparky.lanternring.client.chips;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.chips.Chunk;
import com.sparky.lanternring.chips.Inside;
import com.sparky.lanternring.client.CarvedRenderer;
import com.sparky.lanternring.wound.ChipGrid;
import java.util.List;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🧱 CHIPFALL: draws a thrown {@link Chunk}: a small cuboid cut from its block (one face of it the block's own outside, the
 * rest its inside, so a grass chunk has grass on top and dirt under), tumbling while it flies and still once it lies.
 */
public class ChunkRenderer extends EntityRenderer<Chunk, ChunkRenderer.State> {
	public static class State extends EntityRenderState {
		List<float[]> faces;
		float cx, cy, cz, half, yaw, roll, ax, az;
		int tint = -1;
	}

	public ChunkRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(Chunk e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		BlockState real = e.state();
		int n = e.size();
		// Where in its block it came from, picked by its id: always against the top, so it carries one outside face.
		int seed = e.getId() * 0x9E3779B1;
		int ox = Math.floorMod(seed >> 3, ChipGrid.N - n + 1), oz = Math.floorMod(seed >> 11, ChipGrid.N - n + 1);
		ChipGrid g = ChipGrid.box(ox, ChipGrid.N - n, oz, ox + n, ChipGrid.N, oz + n);
		s.faces = CarvedRenderer.mesh(g, g.boxes(), CarvedRenderer.look(real), CarvedRenderer.look(Inside.of(real)), Inside.own(real), 0x3F);
		s.cx = (ox + n / 2f) / ChipGrid.N;
		s.cy = (ChipGrid.N - n / 2f) / ChipGrid.N;
		s.cz = (oz + n / 2f) / ChipGrid.N;
		s.half = n / 2f / ChipGrid.N;
		s.yaw = e.getYRot();
		s.roll = Mth.lerp(partial, e.rollO, e.roll);
		// Its own tumble axis.
		s.ax = (float) Math.cos(seed * 1e-3);
		s.az = (float) Math.sin(seed * 1e-3);
		s.tint = ChipsClient.tint(real, BlockPos.containing(e.getX(), e.getY(), e.getZ()));
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.faces == null) return;
		int light = s.lightCoords, tint = s.tint;
		List<float[]> faces = s.faces;
		pose.pushPose();
		pose.translate(0, s.half, 0);
		pose.rotateDegrees(Axis.YP, s.yaw);
		// Tumble about a tilted axis; lying still, the roll it had when it stopped is kept but it rests on a face.
		pose.rotateDegrees(Axis.XP, s.roll * s.ax);
		pose.rotateDegrees(Axis.ZP, s.roll * s.az);
		pose.translate(-s.cx, -s.cy, -s.cz);
		out.submitCustomGeometry(pose, CarvedRenderer.TYPE, (p, vc) -> {
			for (float[] f : faces) CarvedRenderer.put(p, vc, f, light, tint);
		});
		pose.popPose();
		super.submit(s, pose, out, camera);
	}
}
