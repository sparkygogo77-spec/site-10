package com.sparky.lanternring.client.trees.rip;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.trees.rip.RipTuning;
import com.sparky.lanternring.trees.rip.RippedTree;
import com.sparky.lanternring.trees.rip.TreePoints;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🌳 TREERIP: draws a {@link RippedTree}: every block of it as the game draws a falling block, turned together by the tree's
 * turn, and under its foot the torn point, blocks of its own stripped wood smaller as they go down (one of five shapes). While
 * it tears out, its soil drops off it clump by clump and it shudders; held, it bobs a little and the point grows in; stuck in
 * the ground it quivers and settles. His own held trees are drawn where this frame's view puts them (smooth at any frame rate);
 * everyone else's where the server says.
 */
public class RippedTreeRenderer extends EntityRenderer<RippedTree, RippedTreeRenderer.State> {
	public static class State extends EntityRenderState {
		final List<MovingBlockRenderState> blocks = new ArrayList<>();
		final List<Vec3> at = new ArrayList<>();
		final List<Vec3> size = new ArrayList<>();
		float way, tilt, wobbleX, wobbleZ;
		Vec3 shift = Vec3.ZERO;
	}

	/** His own held trees: where each was drawn last frame, eased toward where the view wants it. */
	private record Smooth(Vec3 mid, Vec3 fwd, long nanos) {
	}

	private static final Map<Integer, Smooth> SMOOTH = new HashMap<>();

	public RippedTreeRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	private static int hash(RippedTree.Piece p) {
		int h = p.dx() * 73856093 ^ p.dy() * 19349663 ^ p.dz() * 83492791;
		return h & 0x7fffffff;
	}

	@Override
	public void extractRenderState(RippedTree e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.blocks.clear();
		s.at.clear();
		s.size.clear();
		s.shift = Vec3.ZERO;
		s.wobbleX = s.wobbleZ = 0;
		if (!(e.level() instanceof ClientLevel level)) return;
		int st = e.state();
		float age = e.age(partial);
		float way = Mth.rotLerp(partial, e.wayO, e.way()), tilt = Mth.lerp(partial, e.tiltO, e.tilt());
		Minecraft mc = Minecraft.getInstance();
		Vec3 here = new Vec3(s.x, s.y, s.z);
		if (st == RippedTree.HELD && mc.player != null && e.ownerId() == mc.player.getId()) {
			// His own: where this frame's view puts it, eased by its weight (the same easing the server uses each tick).
			Vec3 eye = mc.player.getEyePosition(partial), look = mc.player.getViewVector(partial);
			Vec3[] hf = RippedTree.holdTarget(mc.player, level, eye, look, e.slot(), Math.max(1, TreeRipClient.ownHeld));
			long now = System.nanoTime();
			Smooth was = SMOOTH.get(e.getId());
			float middle = e.middle();
			Vec3 mid, fwd;
			if (was == null) {
				mid = here.add(RippedTree.turn(new Vec3(0, middle, 0), way, tilt));
				fwd = RippedTree.turn(new Vec3(0, -1, 0), way, tilt);
			} else {
				double dt = Math.min(0.25, (now - was.nanos) / 1e9);
				double k = RipTuning.FOLLOW.get() / (1 + e.tonnes() * 0.12);
				double a = 1 - Math.pow(1 - Math.min(0.99, k), dt * 20);
				mid = was.mid.add(hf[0].subtract(was.mid).scale(a));
				fwd = was.fwd.add(hf[1].subtract(was.fwd).scale(Math.min(1, a * 1.3))).normalize();
			}
			SMOOTH.put(e.getId(), new Smooth(mid, fwd, now));
			float[] wt = RippedTree.facing(fwd, way);
			way = wt[0];
			tilt = wt[1];
			Vec3 pos = mid.subtract(RippedTree.turn(new Vec3(0, middle, 0), way, tilt));
			s.shift = pos.subtract(here);
		} else SMOOTH.remove(e.getId());
		if (SMOOTH.size() > 64) SMOOTH.clear();
		// Held: a slow bob, each tree its own.
		if (st == RippedTree.HELD) s.shift = s.shift.add(0, Math.sin(age * 0.11 + e.slot() * 1.7) * 0.07, 0);
		// Tearing out: it shudders, harder at first.
		if (st == RippedTree.RISING) {
			float k = Math.max(0, 1 - age / 16f) * (e.massive() ? 2.2f : 1.3f);
			s.wobbleX = (float) Math.sin(age * 3.1) * k;
			s.wobbleZ = (float) Math.cos(age * 2.6) * k;
		}
		// Stuck: it quivers and settles.
		if (st == RippedTree.STUCK) {
			float k = (float) (Math.exp(-age * 0.09) * 5 * Math.min(1, e.tonnes() / 3 + 0.4));
			s.wobbleX = (float) Math.sin(age * 1.9) * k;
		}
		s.way = way;
		s.tilt = tilt;
		Vec3 origin = here.add(s.shift);
		BlockState wood = null;
		for (RippedTree.Piece p : e.pieces()) {
			if (p.state().getRenderShape() != RenderShape.MODEL) continue;
			if (wood == null && p.kind() == RippedTree.LOG) wood = TreePoints.wood(p.state());
			Vec3 c = e.corner(p);
			if (p.kind() == RippedTree.SOIL || p.kind() == RippedTree.ROOT) {
				if (st != RippedTree.RISING) continue;
				// The soil drops off as it climbs, clump by clump; roots hang on until they snap.
				if (p.kind() == RippedTree.SOIL) {
					float off = 2 + hash(p) % 9;
					if (age > off) {
						float t = age - off;
						float drop = 0.045f * t * t;
						if (drop > 8) continue;
						c = c.add(0, -drop, 0);
					}
				}
			}
			add(s, level, origin, way, tilt, p.state(), c, new Vec3(1, 1, 1), e.ownerId() * 31 + hash(p));
		}
		// The point: grows in as the roots snap off.
		if (wood != null && st != RippedTree.RISING) {
			float w = e.wide();
			float grow = st == RippedTree.HELD || st == RippedTree.DRAGGED ? Math.min(1, age / RipTuning.POINT_TIME.ticks()) : 1;
			grow = grow * grow * (3 - 2 * grow);
			for (TreePoints.Box b : TreePoints.boxes(e.point())) {
				Vec3 sz = new Vec3(b.w() * w, b.h() * w * grow, b.d() * w);
				if (sz.y < 0.01) continue;
				Vec3 c = new Vec3(b.x() * w - sz.x / 2, b.y() * w * grow - sz.y / 2, b.z() * w - sz.z / 2);
				add(s, level, origin, way, tilt, wood, c, sz, 17);
			}
		}
	}

	private static void add(State s, ClientLevel level, Vec3 origin, float way, float tilt, BlockState state, Vec3 corner, Vec3 size, int seed) {
		Vec3 mid = origin.add(RippedTree.turn(corner.add(size.scale(0.5)), way, tilt));
		MovingBlockRenderState m = new MovingBlockRenderState();
		BlockPos at = BlockPos.containing(mid);
		m.randomSeedPos = new BlockPos(seed, 0, 0);
		m.blockPos = at;
		m.blockState = state;
		m.biome = level.getBiome(at);
		m.cardinalLighting = level.cardinalLighting();
		m.lightEngine = level.getLightEngine();
		s.blocks.add(m);
		s.at.add(corner);
		s.size.add(size);
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		pose.pushPose();
		pose.translate(s.shift.x, s.shift.y, s.shift.z);
		// The same three turns as FallingTree.tip (RippedTree.turn): the way onto +Z, tilt about X, turn back.
		pose.rotateDegrees(Axis.YP, s.way);
		pose.rotateDegrees(Axis.XP, s.tilt);
		pose.rotateDegrees(Axis.YP, -s.way);
		if (s.wobbleX != 0) pose.rotateDegrees(Axis.XP, s.wobbleX);
		if (s.wobbleZ != 0) pose.rotateDegrees(Axis.ZP, s.wobbleZ);
		for (int i = 0; i < s.blocks.size(); i++) {
			Vec3 a = s.at.get(i), z = s.size.get(i);
			pose.pushPose();
			pose.translate(a.x, a.y, a.z);
			if (z.x != 1 || z.y != 1 || z.z != 1) pose.scale((float) z.x, (float) z.y, (float) z.z);
			out.submitMovingBlock(pose, s.blocks.get(i), s.outlineColor);
			pose.popPose();
		}
		pose.popPose();
		super.submit(s, pose, out, camera);
	}

	@Override
	protected AABB getBoundingBoxForCulling(RippedTree e, float partial) {
		return e.getBoundingBox().inflate(28);
	}
}
