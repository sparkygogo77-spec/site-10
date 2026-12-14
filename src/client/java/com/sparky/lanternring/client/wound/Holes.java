package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.wound.BlockKind;
import com.sparky.lanternring.wound.WoundNet;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: holes in blocks and what comes out of them: pale splinters from wood, chips from stone, a star in glass, dirt
 * thrown up, sparks off metal. A round that comes out again leaves a bigger, ragged hole behind. At most {@link #MAX}, the
 * oldest goes first; a hole goes with its block, and fades by itself after a minute and a half.
 */
public final class Holes {
	public static final int MAX = 256;
	private static final int STAYS = 1800;

	private static final class Mark {
		BlockPos pos;
		BlockState state;
		Direction face;
		Vec3 at;
		int tile, tint, turn, age, light, smokes;
		float size;
		boolean exit;
	}

	private static final List<Mark> LIVE = new ArrayList<>();
	private static final RandomSource R = RandomSource.create();

	private Holes() {
	}

	/** Holes in blocks there are now. */
	public static int count() {
		return LIVE.size();
	}

	static void clear() {
		LIVE.clear();
	}

	private static float r(float lo, float hi) {
		return lo + R.nextFloat() * (hi - lo);
	}

	static void add(WoundNet.Hole h, ClientLevel level) {
		BlockState state = level.getBlockState(h.pos());
		if (state.isAir()) return;
		BlockKind kind = BlockKind.ALL[Math.floorMod(h.what(), BlockKind.ALL.length)];
		Direction face = Direction.from3DDataValue(h.face());
		int map = 0xFF000000 | state.getMapColor(level, h.pos()).col;
		Mark m = new Mark();
		m.pos = h.pos();
		m.state = state;
		m.face = face;
		m.exit = h.exit();
		m.turn = R.nextInt(4);
		m.tint = 0xFFFFFFFF;
		float k = 0.82f + 0.2f * h.power();
		m.size = k * switch (kind) {
			case WOOD -> 0.13f;
			case STONE -> 0.14f;
			case GLASS, ICE -> 0.24f;
			case DIRT, SAND -> 0.15f;
			case METAL -> 0.11f;
			default -> 0.1f;
		};
		if (h.exit()) m.size *= 1.55f;
		m.tile = switch (kind) {
			case WOOD -> WoundTex.WOOD;
			case STONE -> WoundTex.STONE;
			case GLASS, ICE -> WoundTex.GLASS;
			case DIRT, SAND -> WoundTex.DIRT;
			case METAL -> WoundTex.METAL;
			default -> WoundTex.CLOTH;
		};
		if (kind == BlockKind.SAND) m.tint = mix(map, 0xFFFFFFFF, 0.35f);
		m.at = inside(h.at(), h.pos(), face, m.size);
		m.light = Gibs.light(level, h.at().add(face.getUnitVec3().scale(0.3)));
		m.smokes = kind == BlockKind.LEAVES ? 0 : 5;
		if (kind != BlockKind.LEAVES) {
			LIVE.add(m);
			while (LIVE.size() > MAX) LIVE.remove(0);
		}
		spray(h, level, kind, face, state, map);
	}

	/** The whole mark stays on its block's face. */
	private static Vec3 inside(Vec3 at, BlockPos pos, Direction face, float size) {
		double s = Math.min(0.49, size * 0.8);
		return new Vec3(face.getAxis() == Direction.Axis.X ? at.x : Mth.clamp(at.x, pos.getX() + s, pos.getX() + 1 - s),
				face.getAxis() == Direction.Axis.Y ? at.y : Mth.clamp(at.y, pos.getY() + s, pos.getY() + 1 - s),
				face.getAxis() == Direction.Axis.Z ? at.z : Mth.clamp(at.z, pos.getZ() + s, pos.getZ() + 1 - s));
	}

	private static int mix(int a, int b, float t) {
		return 0xFF000000 | (int) Mth.lerp(t, a >> 16 & 255, b >> 16 & 255) << 16 | (int) Mth.lerp(t, a >> 8 & 255, b >> 8 & 255) << 8 | (int) Mth.lerp(t, a & 255, b & 255);
	}

	/** What flies out: back off the face (a glancing round throws it on ahead), or on with the round where it came out. */
	private static void spray(WoundNet.Hole h, ClientLevel level, BlockKind kind, Direction face, BlockState state, int map) {
		Vec3 n = face.getUnitVec3(), d = h.dir(), along = d.subtract(n.scale(d.dot(n)));
		Vec3 out = h.exit() ? d : n.add(along.scale(0.7)).normalize();
		Vec3 at = h.at().add(n.scale(0.04));
		int chips = switch (kind) {
			case WOOD -> 7;
			case STONE -> 7;
			case GLASS, ICE -> 8;
			case METAL -> 9;
			case DIRT, SAND -> 5;
			default -> 3;
		};
		if (h.exit()) chips = chips * 3 / 2;
		for (int i = 0; i < chips; i++) {
			Vec3 v = out.scale(r(0.06f, 0.26f)).add(r(-0.08f, 0.08f), r(-0.01f, 0.12f), r(-0.08f, 0.08f));
			switch (kind) {
				case WOOD -> Gibs.chip(at, v, r(0.014f, 0.024f), r(0.05f, 0.13f), r(0.014f, 0.024f), WoundTex.WHITE, mix(map, 0xFFF0D8A0, r(0.2f, 0.6f)), 70 + R.nextInt(90));
				case GLASS, ICE -> Gibs.chip(at, v, r(0.02f, 0.06f), r(0.02f, 0.06f), 0.012f, WoundTex.WHITE, 0xFFD6EEF2, 60 + R.nextInt(60));
				case METAL -> {
					Gibs.Piece p = Gibs.chip(at, v.scale(1.5), 0.016f, 0.016f, r(0.03f, 0.07f), WoundTex.WHITE, i % 3 == 0 ? 0xFFFFF4C0 : 0xFFFFB648, 6 + R.nextInt(9));
					p.bright = true;
					p.light = 0xF000F0;
					p.fall = 0.025f;
				}
				default -> {
					float s = r(0.022f, 0.055f);
					Gibs.chip(at, v, s, s * r(0.6f, 1f), s, WoundTex.WHITE, mix(map, i % 2 == 0 ? 0xFF000000 : 0xFFFFFFFF, r(0, 0.22f)), 60 + R.nextInt(80));
				}
			}
		}
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, state);
		int puff = kind == BlockKind.DIRT || kind == BlockKind.SAND ? 16 : kind == BlockKind.METAL ? 0 : kind == BlockKind.LEAVES ? 10 : 6;
		for (int i = 0; i < puff; i++) level.addParticle(dust, at.x, at.y, at.z, out.x * r(0.3f, 2.2f) + r(-0.6f, 0.6f), out.y * r(0.3f, 2.2f) + r(0, 1f), out.z * r(0.3f, 2.2f) + r(-0.6f, 0.6f));
	}

	static void tick(ClientLevel level) {
		for (Iterator<Mark> it = LIVE.iterator(); it.hasNext(); ) {
			Mark m = it.next();
			if (++m.age > STAYS || level.getBlockState(m.pos) != m.state) {
				it.remove();
				continue;
			}
			if (m.smokes > 0 && m.age % 3 == 1) {
				m.smokes--;
				Vec3 n = m.face.getUnitVec3(), at = m.at.add(n.scale(0.03));
				ShotFx.puff(Minecraft.getInstance(), at, new Vec3(n.x * 0.014, n.y * 0.014 + 0.014, n.z * 0.014), 0.3f);
			}
			if (m.age % 40 == 0) m.light = Gibs.light(level, m.at.add(m.face.getUnitVec3().scale(0.3)));
		}
	}

	static void render(LevelRenderContext ctx) {
		if (LIVE.isEmpty()) return;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		IrisIds.cleared(() -> ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			int i = 0;
			for (Mark m : LIVE) {
				Vec3 at = m.at.subtract(cam);
				if (at.lengthSqr() > 80 * 80) continue;
				float size = m.size * Mth.clamp((STAYS - m.age) / 40f, 0, 1), lift = (i++ % 8) * 0.0005f;
				Cut.Spot s = new Cut.Spot(at.toVector3f(), m.face.getUnitVec3().toVector3f(), 0);
				// Where it came out: ragged, a second one turned under it.
				if (m.exit) Cut.decal(new Cut.Spot(new Vector3f(s.at()), s.normal(), 0), size * 0.8f, m.tile, m.turn + 1, lift + 0.002f).draw(null, pose, vc, m.light, OverlayTexture.NO_OVERLAY, m.tint);
				Cut.decal(s, size, m.tile, m.turn, lift).draw(null, pose, vc, m.light, OverlayTexture.NO_OVERLAY, m.tint);
			}
		}));
	}
}
