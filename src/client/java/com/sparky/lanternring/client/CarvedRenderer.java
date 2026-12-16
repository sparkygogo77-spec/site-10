package com.sparky.lanternring.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.wound.ChipGrid;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockStateModelSet;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3fc;

/**
 * 🕳 BLOCKHOLES: draws a block rounds have cut into as the cuboids left of it, each face with the real block's own texture for
 * that side (mapped as the block maps it, so a log on its side keeps its grain), tinted as the block is (grass, leaves), the
 * cut faces inside wearing what the block is inside (🧱 CHIPFALL: a log's bare stripped wood, grass's dirt, stone's cobble;
 * {@link com.sparky.lanternring.chips.Inside}), else its own faces a shade darker. Past {@link #DETAIL} blocks it draws the
 * plain whole block: no detail far away.
 */
public class CarvedRenderer implements BlockEntityRenderer<CarvedBlockEntity, CarvedRenderer.State> {
	/** Past this many blocks the cut is not drawn: the block is drawn whole. */
	public static final double DETAIL = 32;
	public static final RenderType TYPE = RenderTypes.entityCutout(TextureAtlas.LOCATION_BLOCKS);
	private static final Direction[] DIRS = Direction.values();

	/** One side of the real block: uv = u0 + a·ua + b·ub (and v the same), a and b this side's own two axes; tinted or not. */
	public record Side(float u0, float ua, float ub, float v0, float va, float vb, boolean tinted) {
		float u(float a, float b) {
			return u0 + a * ua + b * ub;
		}

		float v(float a, float b) {
			return v0 + a * va + b * vb;
		}
	}

	/** The real block, read once per block state: one Side per direction, and every quad of it for drawing whole. */
	public record Look(Side[] sides, List<float[]> whole) {
	}

	/** The faces of one cut, ready to draw: 4 corners × (x, y, z, u, v), then normal index and shade. */
	record Mesh(int version, int open, BlockState real, List<float[]> faces) {
	}

	private static final Map<BlockState, Look> LOOKS = new HashMap<>();
	private static final Map<CarvedBlockEntity, Mesh> MESHES = new WeakHashMap<>();
	private static BlockStateModelSet lookedFor;

	public static class State extends BlockEntityRenderState {
		BlockState real;
		boolean far;
		int tint = -1;
		Mesh mesh;
		Look look, inside;
		boolean own;
	}

	public static void register() {
		BlockEntityRenderers.register(ModRegistry.CARVED_ENTITY, ctx -> new CarvedRenderer());
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(CarvedBlockEntity c, State state, float partialTick, Vec3 camera, ModelFeatureRenderer.CrumblingOverlay breaking) {
		BlockEntityRenderer.super.extractRenderState(c, state, partialTick, camera, breaking);
		state.real = c.real();
		state.look = look(state.real);
		state.inside = look(com.sparky.lanternring.chips.Inside.of(state.real));
		state.own = com.sparky.lanternring.chips.Inside.own(state.real);
		BlockPos pos = c.getBlockPos();
		state.far = camera.distanceToSqr(Vec3.atCenterOf(pos)) > DETAIL * DETAIL;
		Level level = c.getLevel();
		state.tint = -1;
		if (level instanceof net.minecraft.client.multiplayer.ClientLevel cl) {
			BlockTintSource src = Minecraft.getInstance().getBlockColors().getTintSource(state.real, 0);
			if (src != null) state.tint = src.colorInWorld(state.real, cl, pos);
		}
		state.mesh = null;
		if (state.far || level == null) return;
		// Sides that face an open neighbour are drawn; sides against a whole opaque block are not.
		int open = 0;
		for (Direction d : DIRS) if (!level.getBlockState(pos.relative(d)).isSolidRender()) open |= 1 << d.ordinal();
		Mesh m = MESHES.get(c);
		if (m == null || m.version != c.version() || m.open != open || m.real != state.real) {
			m = new Mesh(c.version(), open, state.real, mesh(c.grid(), c.boxes(), state.look, state.inside, state.own, open));
			MESHES.put(c, m);
		}
		state.mesh = m;
	}

	@Override
	public void submit(State state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera) {
		if (state.real == null || state.look == null) return;
		int light = state.lightCoords, tint = state.tint;
		Look look = state.look;
		if (state.far || state.mesh == null) {
			collector.submitCustomGeometry(pose, TYPE, (p, vc) -> {
				for (float[] f : look.whole) put(p, vc, f, light, tint);
			});
			return;
		}
		List<float[]> faces = state.mesh.faces;
		collector.submitCustomGeometry(pose, TYPE, (p, vc) -> {
			for (float[] f : faces) put(p, vc, f, light, tint);
		});
	}

	/** f: 4 × (x y z u v), normal direction, shade (0..1), tinted (1/0). */
	public static void put(PoseStack.Pose pose, VertexConsumer vc, float[] f, int light, int tint) {
		Direction n = DIRS[(int) f[20]];
		float shade = f[21];
		int r = 255, g = 255, b = 255;
		if (f[22] > 0 && tint != -1) {
			r = tint >> 16 & 0xFF;
			g = tint >> 8 & 0xFF;
			b = tint & 0xFF;
		}
		int argb = 0xFF << 24 | (int) (r * shade) << 16 | (int) (g * shade) << 8 | (int) (b * shade);
		for (int i = 0; i < 4; i++) {
			int k = i * 5;
			vc.addVertex(pose, f[k], f[k + 1], f[k + 2]).setColor(argb).setUv(f[k + 3], f[k + 4]).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
					.setNormal(pose, n.getStepX(), n.getStepY(), n.getStepZ());
		}
	}

	/** Every visible side of every cuboid left. A side is drawn where any sixteenth across it is open. */
	public static List<float[]> mesh(ChipGrid grid, List<int[]> boxes, Look look, int open) {
		return mesh(grid, boxes, look, look, false, open);
	}

	/** {@code inside}: the look of the cut faces; {@code own}: it is the block's own inside, drawn at nearly full light. */
	public static List<float[]> mesh(ChipGrid grid, List<int[]> boxes, Look look, Look inside, boolean own, int open) {
		List<float[]> out = new ArrayList<>();
		final float s = 1f / ChipGrid.N;
		for (int[] bx : boxes) {
			for (Direction d : DIRS) {
				if (!exposed(grid, bx, d, open)) continue;
				int ax = d.getStepX(), ay = d.getStepY(), az = d.getStepZ();
				float x0 = bx[0] * s, y0 = bx[1] * s, z0 = bx[2] * s, x1 = bx[3] * s, y1 = bx[4] * s, z1 = bx[5] * s;
				// On the block's own outside, or a cut face inside it?
				boolean outer = ax > 0 ? bx[3] == ChipGrid.N : ax < 0 ? bx[0] == 0 : ay > 0 ? bx[4] == ChipGrid.N : ay < 0 ? bx[1] == 0 : az > 0 ? bx[5] == ChipGrid.N : bx[2] == 0;
				float[][] c = corners(d, x0, y0, z0, x1, y1, z1);
				Side side = (outer ? look : inside).sides[d.ordinal()];
				float[] f = new float[23];
				for (int i = 0; i < 4; i++) {
					float[] p = c[i];
					float a = axisA(d, p), b = axisB(d, p);
					int k = i * 5;
					f[k] = p[0];
					f[k + 1] = p[1];
					f[k + 2] = p[2];
					f[k + 3] = side == null ? 0 : side.u(a, b);
					f[k + 4] = side == null ? 0 : side.v(a, b);
				}
				f[20] = d.ordinal();
				f[21] = outer ? 1f : own ? 0.9f : 0.78f;
				f[22] = side != null && side.tinted ? 1 : 0;
				out.add(f);
			}
		}
		return out;
	}

	private static boolean exposed(ChipGrid grid, int[] bx, Direction d, int open) {
		int ax = d.getStepX(), ay = d.getStepY(), az = d.getStepZ();
		// The layer of sixteenths just across this side.
		int lx0 = ax > 0 ? bx[3] : ax < 0 ? bx[0] - 1 : bx[0], lx1 = ax != 0 ? lx0 + 1 : bx[3];
		int ly0 = ay > 0 ? bx[4] : ay < 0 ? bx[1] - 1 : bx[1], ly1 = ay != 0 ? ly0 + 1 : bx[4];
		int lz0 = az > 0 ? bx[5] : az < 0 ? bx[2] - 1 : bx[2], lz1 = az != 0 ? lz0 + 1 : bx[5];
		if (lx0 < 0 || ly0 < 0 || lz0 < 0 || lx0 >= ChipGrid.N && ax > 0 || ly0 >= ChipGrid.N && ay > 0 || lz0 >= ChipGrid.N && az > 0)
			return (open >> d.ordinal() & 1) != 0;
		for (int x = lx0; x < lx1; x++) for (int y = ly0; y < ly1; y++) for (int z = lz0; z < lz1; z++) if (!grid.at(x, y, z)) return true;
		return false;
	}

	/** A side's two own axes, as a vanilla full-block face lays its texture: a across, b down. */
	private static float axisA(Direction d, float[] p) {
		return switch (d) {
			case UP, DOWN, SOUTH -> p[0];
			case NORTH -> 1 - p[0];
			case WEST -> p[2];
			case EAST -> 1 - p[2];
		};
	}

	private static float axisB(Direction d, float[] p) {
		return switch (d) {
			case UP -> p[2];
			case DOWN -> 1 - p[2];
			default -> 1 - p[1];
		};
	}

	/** Corners counter-clockwise seen from outside. */
	private static float[][] corners(Direction d, float x0, float y0, float z0, float x1, float y1, float z1) {
		return switch (d) {
			case UP -> new float[][] {{x0, y1, z0}, {x0, y1, z1}, {x1, y1, z1}, {x1, y1, z0}};
			case DOWN -> new float[][] {{x0, y0, z1}, {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}};
			case NORTH -> new float[][] {{x1, y1, z0}, {x1, y0, z0}, {x0, y0, z0}, {x0, y1, z0}};
			case SOUTH -> new float[][] {{x0, y1, z1}, {x0, y0, z1}, {x1, y0, z1}, {x1, y1, z1}};
			case WEST -> new float[][] {{x0, y1, z0}, {x0, y0, z0}, {x0, y0, z1}, {x0, y1, z1}};
			case EAST -> new float[][] {{x1, y1, z1}, {x1, y0, z1}, {x1, y0, z0}, {x1, y1, z0}};
		};
	}

	/** The real block's look, worked out once per block state (and again after a resource reload). */
	public static Look look(BlockState real) {
		BlockStateModelSet models = Minecraft.getInstance().getModelManager().getBlockStateModelSet();
		if (models != lookedFor) {
			LOOKS.clear();
			MESHES.clear();
			lookedFor = models;
		}
		return LOOKS.computeIfAbsent(real, s -> build(models, s));
	}

	private static Look build(BlockStateModelSet models, BlockState real) {
		Side[] sides = new Side[6];
		List<float[]> whole = new ArrayList<>();
		try {
			List<BlockStateModelPart> parts = new ArrayList<>();
			models.get(real).collectParts(RandomSource.create(42L), parts);
			for (BlockStateModelPart part : parts) {
				all(whole, sides, part.getQuads(null));
				for (Direction d : DIRS) all(whole, sides, part.getQuads(d));
			}
		} catch (RuntimeException e) {
			whole.clear();
		}
		// A side the model does not give takes the block's particle texture whole.
		TextureAtlasSprite particle = null;
		try {
			particle = models.getParticleMaterial(real).sprite();
		} catch (RuntimeException ignored) {
		}
		for (int i = 0; i < 6; i++) if (sides[i] == null && particle != null)
			sides[i] = new Side(particle.getU0(), particle.getU1() - particle.getU0(), 0, particle.getV0(), 0, particle.getV1() - particle.getV0(), false);
		if (whole.isEmpty()) whole.addAll(mesh(ChipGrid.full(), ChipGrid.full().boxes(), new Look(sides, List.of()), 0x3F));
		return new Look(sides, whole);
	}

	private static void all(List<float[]> whole, Side[] sides, List<BakedQuad> quads) {
		for (BakedQuad q : quads) {
			Direction d = q.direction();
			float[] f = new float[23];
			float[][] p = new float[4][];
			float[] u = new float[4], v = new float[4];
			for (int i = 0; i < 4; i++) {
				Vector3fc pos = q.position(i);
				long packed = q.packedUV(i);
				p[i] = new float[] {pos.x(), pos.y(), pos.z()};
				u[i] = UVPair.unpackU(packed);
				v[i] = UVPair.unpackV(packed);
				int k = i * 5;
				f[k] = pos.x();
				f[k + 1] = pos.y();
				f[k + 2] = pos.z();
				f[k + 3] = u[i];
				f[k + 4] = v[i];
			}
			boolean tinted = q.materialInfo().isTinted();
			f[20] = d.ordinal();
			f[21] = 1;
			f[22] = tinted ? 1 : 0;
			whole.add(f);
			// The first quad lying on the block's own side gives that side's texture mapping.
			if (sides[d.ordinal()] == null && onSide(d, p)) sides[d.ordinal()] = side(d, p, u, v, tinted);
		}
	}

	private static boolean onSide(Direction d, float[][] p) {
		int axis = d.getAxis().ordinal();
		float want = d.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0;
		for (float[] c : p) if (Math.abs(c[axis] - want) > 1e-3) return false;
		return true;
	}

	/** Solves uv = uv0 + a·ua + b·ub from three corners of the quad. */
	private static Side side(Direction d, float[][] p, float[] u, float[] v, boolean tinted) {
		float a0 = axisA(d, p[0]), b0 = axisB(d, p[0]), a1 = axisA(d, p[1]), b1 = axisB(d, p[1]), a2 = axisA(d, p[2]), b2 = axisB(d, p[2]);
		float da1 = a1 - a0, db1 = b1 - b0, da2 = a2 - a0, db2 = b2 - b0, det = da1 * db2 - da2 * db1;
		if (Math.abs(det) < 1e-6) return null;
		float ua = ((u[1] - u[0]) * db2 - (u[2] - u[0]) * db1) / det, ub = (da1 * (u[2] - u[0]) - da2 * (u[1] - u[0])) / det;
		float va = ((v[1] - v[0]) * db2 - (v[2] - v[0]) * db1) / det, vb = (da1 * (v[2] - v[0]) - da2 * (v[1] - v[0])) / det;
		return new Side(u[0] - a0 * ua - b0 * ub, ua, ub, v[0] - a0 * va - b0 * vb, va, vb, tinted);
	}

	@Override
	public int getViewDistance() {
		return 512;
	}

	@Override
	public boolean shouldRenderOffScreen() {
		return false;
	}
}
