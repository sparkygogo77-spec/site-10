package com.sparky.lanternring.client.toolkit;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.toolkit.FallingTree;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT: draws a {@link FallingTree}: every block of it as the game draws a falling block, turned together about the hinge
 * by the lean the tree has this frame (the same lean the server works out), each lit by where it is now.
 */
public class FallingTreeRenderer extends EntityRenderer<FallingTree, FallingTreeRenderer.State> {
	public static class State extends EntityRenderState {
		final List<MovingBlockRenderState> blocks = new ArrayList<>();
		final List<Vec3> rel = new ArrayList<>();
		float way, angle;
	}

	public FallingTreeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(FallingTree e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.blocks.clear();
		s.rel.clear();
		s.way = e.way();
		s.angle = e.angle(e.age(partial));
		if (!(e.level() instanceof ClientLevel level)) return;
		BlockPos cut = e.cut();
		for (FallingTree.Piece p : e.pieces()) {
			if (p.state().getRenderShape() != RenderShape.MODEL) continue;
			Vec3 now = e.placed(p, s.angle);
			MovingBlockRenderState m = new MovingBlockRenderState();
			BlockPos here = BlockPos.containing(now);
			m.randomSeedPos = cut.offset(p.dx(), p.dy(), p.dz());
			m.blockPos = here;
			m.blockState = p.state();
			m.biome = level.getBiome(here);
			m.cardinalLighting = level.cardinalLighting();
			m.lightEngine = level.getLightEngine();
			s.blocks.add(m);
			s.rel.add(new Vec3(cut.getX() + p.dx() - e.getX(), cut.getY() + p.dy() - e.getY(), cut.getZ() + p.dz() - e.getZ()));
		}
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		pose.pushPose();
		// The same three turns as FallingTree.tip: the way onto +Z, lean about X, turn back.
		pose.rotateDegrees(Axis.YP, s.way);
		pose.rotateDegrees(Axis.XP, s.angle);
		pose.rotateDegrees(Axis.YP, -s.way);
		for (int i = 0; i < s.blocks.size(); i++) {
			Vec3 r = s.rel.get(i);
			pose.pushPose();
			pose.translate(r.x, r.y, r.z);
			out.submitMovingBlock(pose, s.blocks.get(i), s.outlineColor);
			pose.popPose();
		}
		pose.popPose();
		super.submit(s, pose, out, camera);
	}

	@Override
	protected AABB getBoundingBoxForCulling(FallingTree e, float partial) {
		return e.getBoundingBox().inflate(24, 4, 24).expandTowards(0, 30, 0);
	}

}
