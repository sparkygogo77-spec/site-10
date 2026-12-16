package com.sparky.lanternring.client.siege;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.sparky.lanternring.siege.SiegeRam;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 🏰 SIEGENIGHT: the horde's battering ram, built from real blocks the way the game draws a falling block: a dark-oak frame on
 * four turning log wheels, a pitched plank roof, and under it a spruce trunk with an iron head hanging from two chains. The trunk
 * swings with the server's beat ({@link SiegeRam#swingAt}): drawn back slowly, driven forward hard on the hit, then settling.
 */
public class SiegeRamRenderer extends EntityRenderer<SiegeRam, SiegeRamRenderer.State> {
	public static class State extends EntityRenderState {
		final Map<BlockState, MovingBlockRenderState> blocks = new HashMap<>();
		float yaw, rolled, swing, hurt;
	}

	private static final BlockState TRUNK = Blocks.SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
	private static final BlockState WHEEL = Blocks.STRIPPED_SPRUCE_LOG.defaultBlockState().setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
	private static final BlockState FRAME = Blocks.DARK_OAK_PLANKS.defaultBlockState();
	private static final BlockState ROOF = Blocks.SPRUCE_PLANKS.defaultBlockState();
	private static final BlockState HEAD = Blocks.IRON_BLOCK.defaultBlockState();
	private static final BlockState CHAIN = Blocks.IRON_CHAIN.defaultBlockState();
	private static final BlockState[] ALL = {TRUNK, WHEEL, FRAME, ROOF, HEAD, CHAIN};

	public SiegeRamRenderer(EntityRendererProvider.Context ctx) {
		super(ctx);
		shadowRadius = 1.4f;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SiegeRam e, State s, float partial) {
		super.extractRenderState(e, s, partial);
		s.yaw = Mth.rotLerp(partial, e.yRotO, e.getYRot());
		s.rolled = Mth.lerp(partial, e.rolledO, e.rolled);
		s.hurt = e.hurtTime > 0 ? e.hurtTime / 10f : 0;
		float age = e.tickCount - e.swingAt() + partial;
		// Back over DRAW ticks, forward in the last eight to the hit, then easing home.
		if (age < 0 || age > SiegeRam.HIT + 20) s.swing = 0;
		else if (age < SiegeRam.DRAW) s.swing = -ease(age / SiegeRam.DRAW);
		else if (age < SiegeRam.HIT) {
			float k = (age - SiegeRam.DRAW) / (SiegeRam.HIT - SiegeRam.DRAW);
			s.swing = -1 + 1.45f * k * k;
		} else s.swing = 0.45f * (1 - ease((age - SiegeRam.HIT) / 20f));
		s.blocks.clear();
		if (!(e.level() instanceof ClientLevel level)) return;
		BlockPos at = e.blockPosition().above();
		for (BlockState b : ALL) {
			MovingBlockRenderState m = new MovingBlockRenderState();
			m.randomSeedPos = at;
			m.blockPos = at;
			m.blockState = b;
			m.biome = level.getBiome(at);
			m.cardinalLighting = level.cardinalLighting();
			m.lightEngine = level.getLightEngine();
			s.blocks.put(b, m);
		}
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.blocks.isEmpty()) {
			super.submit(s, pose, out, camera);
			return;
		}
		pose.pushPose();
		// Local +Z is the way the ram faces.
		pose.rotateDegrees(Axis.YP, -s.yaw);
		if (s.hurt > 0) pose.rotateDegrees(Axis.ZP, Mth.sin(s.hurt * 9f) * 2f * s.hurt);
		// Wheels: four log rounds that turn with the ground covered.
		float turn = s.rolled / 0.35f * Mth.RAD_TO_DEG;
		for (int i = 0; i < 4; i++) {
			float x = i % 2 == 0 ? -1.15f : 1.15f, z = i < 2 ? -0.9f : 0.9f;
			pose.pushPose();
			pose.translate(x, 0.35f, z);
			pose.rotateDegrees(Axis.XP, turn);
			box(pose, out, s, WHEEL, -0.12f, -0.35f, -0.35f, 0.24f, 0.7f, 0.7f);
			pose.popPose();
		}
		// Frame: axles, sills, four posts and a ridge beam.
		box(pose, out, s, FRAME, -1.3f, 0.28f, -0.95f, 2.6f, 0.14f, 0.14f);
		box(pose, out, s, FRAME, -1.3f, 0.28f, 0.81f, 2.6f, 0.14f, 0.14f);
		box(pose, out, s, FRAME, -1.05f, 0.42f, -1.3f, 0.2f, 0.18f, 2.6f);
		box(pose, out, s, FRAME, 0.85f, 0.42f, -1.3f, 0.2f, 0.18f, 2.6f);
		for (int i = 0; i < 4; i++) {
			float x = i % 2 == 0 ? -1.05f : 0.85f, z = i < 2 ? -1.25f : 1.05f;
			box(pose, out, s, FRAME, x, 0.6f, z, 0.2f, 1.45f, 0.2f);
		}
		box(pose, out, s, FRAME, -0.1f, 2.05f, -1.3f, 0.2f, 0.2f, 2.6f);
		// Roof: two pitched plank sides meeting on the ridge.
		for (int side = -1; side <= 1; side += 2) {
			pose.pushPose();
			pose.translate(0, 2.2f, 0);
			pose.rotateDegrees(Axis.ZP, side * 32f);
			box(pose, out, s, ROOF, side < 0 ? 0f : -1.45f, -0.08f, -1.4f, 1.45f, 0.1f, 2.8f);
			pose.popPose();
		}
		// The trunk on its chains, swinging about the ridge.
		float back = s.swing * 0.75f;
		for (int i = 0; i < 2; i++) {
			float z = i == 0 ? -0.7f : 0.7f;
			pose.pushPose();
			pose.translate(0, 2.05f, z);
			pose.rotateDegrees(Axis.XP, -back * 38f);
			box(pose, out, s, CHAIN, -0.5f, -1.0f, -0.5f, 1f, 1.0f, 1f);
			pose.popPose();
		}
		pose.pushPose();
		pose.translate(0, 2.05f, 0);
		pose.rotateDegrees(Axis.XP, -back * 38f);
		pose.translate(0, -1.05f, 0);
		box(pose, out, s, TRUNK, -0.26f, -0.26f, -1.6f, 0.52f, 0.52f, 3.1f);
		box(pose, out, s, HEAD, -0.32f, -0.32f, 1.45f, 0.64f, 0.64f, 0.5f);
		pose.popPose();
		pose.popPose();
		super.submit(s, pose, out, camera);
	}

	private static void box(PoseStack pose, SubmitNodeCollector out, State s, BlockState b, float x, float y, float z, float sx, float sy, float sz) {
		MovingBlockRenderState m = s.blocks.get(b);
		if (m == null) return;
		pose.pushPose();
		pose.translate(x, y, z);
		pose.scale(sx, sy, sz);
		out.submitMovingBlock(pose, m, s.outlineColor);
		pose.popPose();
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0, 1);
		return t * t * (3 - 2 * t);
	}

	@Override
	protected AABB getBoundingBoxForCulling(SiegeRam e, float partial) {
		return e.getBoundingBox().inflate(2, 1, 2);
	}
}
