package com.sparky.lanternring.client.gunbench;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.client.wound.GunModels;
import com.sparky.lanternring.gunbench.GunBenchBlock;
import com.sparky.lanternring.gunbench.GunBenchBlockEntity;
import com.sparky.lanternring.gunbench.GunBuild;
import com.sparky.lanternring.gunbench.GunParts;
import com.sparky.lanternring.wound.Rig;
import com.sparky.lanternring.zombies.GunSpec;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH: the gun that lies on a bench hangs on its pegboard over both halves, with all its parts, held by two steel pegs that reach into it. */
public final class BenchRenderer implements BlockEntityRenderer<GunBenchBlockEntity, BenchRenderer.State> {
	public static final class State extends BlockEntityRenderState {
		GunSpec spec;
		GunBuild build = GunBuild.NONE;
		float turn;
	}

	private static final Identifier STEEL = LanternRing.id("textures/block/gun_bench_steel.png");
	/** The board's face and the middle of its height, from the middle of the bench's floor; the room on it. */
	private static final float BOARD = -0.375f, UP = 1.41f, WIDE = 1.86f, HIGH = 0.86f;

	static void register() {
		BlockEntityRenderers.register(ModRegistry.GUN_BENCH_ENTITY, ctx -> new BenchRenderer());
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(GunBenchBlockEntity b, State s, float partial, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(b, s, partial, camera, breaking);
		s.spec = GunClient.spec(b.gun());
		s.build = GunBuild.of(b.gun());
		s.turn = b.getBlockState().getValue(GunBenchBlock.FACING).toYRot();
	}

	@Override
	public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
		if (s.spec == null) return;
		float[] x = GunDraw.bounds(s.spec, s.build);
		// 🧪 GUNLAB (J, note 67: "gun on the gun bench is too big"): a rifle as it is, a pistol half again its size, so it reads from the room.
		float size = Math.min(GunParts.rifle(s.spec.id) ? 1 : 1.5f, Math.min(WIDE / (x[3] - x[0]), HIGH / (x[4] - x[1])));
		// Its far side just clears the board, whatever sticks out of it.
		float mx = (x[0] + x[3]) / 2, my = (x[1] + x[4]) / 2, z = BOARD + 0.05f - x[2] * size;
		pose.pushPose();
		pose.translate(0.5f, 0, 0.5f);
		pose.rotateDegrees(Axis.YP, -s.turn);
		pose.translate(0.5f, UP, 0);
		GunModels.Places g = GunModels.of(s.spec);
		for (float px : new float[] {g.fore().x, g.grip().x + 0.03f}) peg(pose, out, (px - mx) * size, (g.bore() - 0.004f - my) * size, z, s.lightCoords);
		pose.translate(-mx * size, -my * size, z);
		pose.scale(size, size, size);
		GunDraw.submit(pose, out, s.spec, s.build, Rig.Play.of("g_idle", 0, true), false, null, s.lightCoords, OverlayTexture.NO_OVERLAY);
		pose.popPose();
	}

	/** A plate on the board and a bar from it to the middle of the gun. */
	private static void peg(PoseStack pose, SubmitNodeCollector out, float x, float y, float z, int light) {
		out.submitCustomGeometry(pose, RenderTypes.entityCutout(STEEL), (p, vc) -> {
			box(p, vc, x - 0.09f, y - 0.06f, BOARD - 0.01f, x + 0.09f, y + 0.06f, BOARD + 0.02f, light);
			box(p, vc, x - 0.04f, y - 0.03f, BOARD, x + 0.04f, y + 0.03f, z, light);
		});
	}

	private static void box(PoseStack.Pose p, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1, int light) {
		float[][][] faces = {
				{{x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}, {x0, y1, z1}, {0, 0, 1}}, {{x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}, {x1, y1, z0}, {0, 0, -1}},
				{{x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}, {x1, y1, z1}, {1, 0, 0}}, {{x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}, {x0, y1, z0}, {-1, 0, 0}},
				{{x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}, {x0, y1, z0}, {0, 1, 0}}, {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {0, -1, 0}}};
		for (float[][] f : faces) {
			float w = Mth.clamp(Math.abs(f[1][0] - f[0][0]) + Math.abs(f[1][2] - f[0][2]), 0, 0.7f), h = Mth.clamp(Math.abs(f[2][1] - f[1][1]) + Math.abs(f[2][2] - f[1][2]), 0, 0.7f);
			for (int i = 0; i < 4; i++) vc.addVertex(p, f[i][0], f[i][1], f[i][2]).setColor(-1).setUv(0.25f + (i == 1 || i == 2 ? w : 0), 0.25f + (i < 2 ? h : 0))
					.setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(p, f[4][0], f[4][1], f[4][2]);
		}
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return true;
	}
}
