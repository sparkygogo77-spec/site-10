package com.sparky.lanternring.client.wound;

import com.sparky.lanternring.client.IrisIds;
import com.sparky.lanternring.wound.Creatures;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.Wounds;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * 🩸 BULLETWOUND: blood of those that bleed: a spray where the round went on, then drips from the wound while it lasts, faster
 * the worse it is, leaving a trail of small splats that run together where it stands. A zombie has none: it gives dust and dry
 * crumbs. At most {@link #MAX} drops and splats; a splat dries away after a minute.
 */
public final class Drops {
	public static final int MAX = 200;
	private static final int STAYS = 1200;

	private static final class Drop {
		Vec3 at, was, vel;
		float size;
		int light, ink;
	}

	private static final class Splat {
		Vec3 at;
		int ink;
		Direction face;
		float size, grown;
		int age, light, turn;
	}

	private static final List<Drop> FALLING = new ArrayList<>();
	private static final List<Splat> SPLATS = new ArrayList<>();
	/** 🩸 BODIES: pools under bodies that bled, kept ten minutes and apart from the splats so a burst of drops never wipes them. */
	private static final List<Splat> POOLS = new ArrayList<>();
	private static final int POOL_STAYS = 12000, MAX_POOLS = 64;
	private static final RandomSource R = RandomSource.create();

	private Drops() {
	}

	/** Drops in the air and splats lying. */
	public static int count() {
		return FALLING.size() + SPLATS.size();
	}

	public static int pools() {
		return POOLS.size();
	}

	private static final int RED_INK = 0xFFFFFFFF;

	/** The colour its blood is drawn in: red is in the picture, any other is inked over the grey one. */
	static int ink(Creatures.Creature made) {
		return WoundTex.red(made) ? RED_INK : WoundTex.bright(made.blood());
	}

	static void clear() {
		FALLING.clear();
		SPLATS.clear();
		POOLS.clear();
	}

	private static float r(float lo, float hi) {
		return lo + R.nextFloat() * (hi - lo);
	}

	private static void drop(ClientLevel level, Vec3 at, Vec3 vel, float size, int ink) {
		if (!HitClient.settings.blood) return;
		if (level.getFluidState(net.minecraft.core.BlockPos.containing(at)).is(net.minecraft.tags.FluidTags.WATER)) {
			// In water it hangs as a cloud.
			int c = ink == RED_INK ? 0x8A1512 : ink;
			level.addParticle(new net.minecraft.core.particles.DustParticleOptions(c & 0xFFFFFF, 1.6f), at.x, at.y, at.z, vel.x * 0.2, 0.01, vel.z * 0.2);
			return;
		}
		Drop d = new Drop();
		d.ink = ink;
		d.at = d.was = at;
		d.vel = vel;
		d.size = size;
		d.light = Gibs.light(level, at);
		FALLING.add(d);
		while (count() > MAX) {
			if (!SPLATS.isEmpty()) SPLATS.remove(0);
			else FALLING.remove(0);
		}
	}

	static void hit(WoundNet.BodyHit h, ClientLevel level) {
		Vec3 at = h.at(), dir = h.dir();
		if ((h.flags() & WoundNet.BLEEDS) != 0) {
			Entity of = level.getEntity(h.entity());
			int ink = of == null ? RED_INK : ink(Creatures.of(of)), n = Math.round(7 + 5 * h.power());
			for (int i = 0; i < n; i++) {
				// Most go on with the round, some come back at the gun.
				float k = i % 4 == 0 ? -r(0.04f, 0.12f) : r(0.06f, 0.3f);
				drop(level, at.add(dir.scale(i % 4 == 0 ? -0.03 : 0.25)), dir.scale(k).add(r(-0.07f, 0.07f), r(-0.02f, 0.12f), r(-0.07f, 0.07f)), r(0.022f, 0.05f), ink);
			}
			return;
		}
		// Dust: dry rot for the dead, what it is made of for anything else.
		Entity of = level.getEntity(h.entity());
		Creatures.Stuff stuff = of == null ? Creatures.Stuff.DRY : Creatures.of(of).stuff();
		var dust = new BlockParticleOption(ParticleTypes.BLOCK, (switch (stuff) {
			case BONE -> Blocks.BONE_BLOCK;
			case STONE -> Blocks.PRISMARINE;
			case METAL -> Blocks.IRON_BLOCK;
			case WOOD -> Blocks.OAK_PLANKS;
			case LIGHT -> Blocks.SEA_LANTERN;
			case SLIME -> of instanceof net.minecraft.world.entity.animal.golem.SnowGolem ? Blocks.SNOW_BLOCK : of.getType() == net.minecraft.world.entity.EntityTypes.MAGMA_CUBE ? Blocks.MAGMA_BLOCK : Blocks.SLIME_BLOCK;
			case CHITIN -> Blocks.COAL_BLOCK;
			case FLESH -> Blocks.COARSE_DIRT;
			default -> h.headNow() != h.headWas() ? Blocks.PACKED_MUD : Blocks.SOUL_SOIL;
		}).defaultBlockState());
		if (stuff == Creatures.Stuff.METAL) for (int i = 0; i < 7; i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, -dir.x * r(0.2f, 1.4f) + r(-0.5f, 0.5f), r(0, 0.8f), -dir.z * r(0.2f, 1.4f) + r(-0.5f, 0.5f));
		if (stuff == Creatures.Stuff.LIGHT) for (int i = 0; i < 12; i++) level.addParticle(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, r(-0.9f, 0.9f), r(-0.1f, 1.1f), r(-0.9f, 0.9f));
		for (int i = 0; i < 8; i++) level.addParticle(dust, at.x, at.y, at.z, dir.x * r(-0.4f, 1.6f) + r(-0.5f, 0.5f), r(0, 0.9f), dir.z * r(-0.4f, 1.6f) + r(-0.5f, 0.5f));
		for (int i = 0; i < 3; i++) ShotFx.puff(Minecraft.getInstance(), at, new Vec3(dir.x * r(0, 0.08f), r(0, 0.03f), dir.z * r(0, 0.08f)), 0.35f);
	}

	static void tick(Minecraft mc) {
		ClientLevel level = mc.level;
		for (Entity e : level.entitiesForRendering()) if (e instanceof LivingEntity l && (l.isAlive() || CorpseClient.lies(l))) drips(mc, level, l);
		for (Iterator<Drop> it = FALLING.iterator(); it.hasNext(); ) {
			Drop d = it.next();
			d.was = d.at;
			d.vel = new Vec3(d.vel.x * 0.97, d.vel.y - 0.045, d.vel.z * 0.97);
			Vec3 to = d.at.add(d.vel);
			BlockHitResult b = level.clip(new ClipContext(d.at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
			d.at = to;
			if (b.getType() == HitResult.Type.MISS) {
				if (d.at.y < level.getMinY() - 8) it.remove();
				continue;
			}
			it.remove();
			if (level.getFluidState(b.getBlockPos()).isEmpty()) splat(level, b, d.size, d.ink);
		}
		for (Iterator<Splat> it = POOLS.iterator(); it.hasNext(); ) {
			Splat s = it.next();
			if (s.grown < s.size) s.grown = Math.min(s.size, s.grown + 0.006f);
			if (++s.age > POOL_STAYS) it.remove();
		}
		for (Iterator<Splat> it = SPLATS.iterator(); it.hasNext(); ) {
			Splat s = it.next();
			if (s.grown < s.size) s.grown = Math.min(s.size, s.grown + 0.02f);
			if (++s.age > STAYS || s.age % 20 == 0 && level.getBlockState(net.minecraft.core.BlockPos.containing(s.at.subtract(s.face.getUnitVec3().scale(0.05)))).isAir()) it.remove();
		}
	}

	/** From its newest wound, quicker the worse it is. */
	private static void drips(Minecraft mc, ClientLevel level, LivingEntity e) {
		Wounds w = Wounds.of(e);
		if (w.bleed <= 0 || level.getGameTime() > w.dripsUntil || w.holes.isEmpty()) return;
		int every = Math.round(Mth.lerp(w.bleed, 13, 3));
		if ((level.getGameTime() + e.getId()) % every != 0 || mc.player == null || mc.player.distanceToSqr(e) > 48 * 48) return;
		Wounds.Hole h = w.holes.get(w.holes.size() - 1 - (R.nextInt(3) == 0 && w.holes.size() > 1 ? 1 : 0));
		Matrix4f turn = new Matrix4f().rotateY((180 - e.yBodyRot) * Mth.DEG_TO_RAD);
		// A body lying dead bleeds from where its wound is now.
		com.sparky.lanternring.body.CorpseState dead = CorpseClient.lies(e) ? com.sparky.lanternring.body.CorpseState.of(e) : null;
		if (dead != null) com.sparky.lanternring.body.CorpseState.lying(turn, dead, e.getType().getDimensions().width(), 1);
		Vector3f p = turn.transformPosition(new Vector3f(h.x(), h.y(), h.z()));
		// 🩸 BODIES (J, note 67: "the blood needs to come out at a angle more instead of dropping out right where the hole is"):
		// it spurts out of the hole along the line the round made, in beats, harder the worse it bleeds.
		Vector3f out = h.node() < 0 ? turn.transformDirection(new Vector3f(-h.dx(), -h.dy(), -h.dz())) : new Vector3f(R.nextFloat() - 0.5f, 0.3f, R.nextFloat() - 0.5f);
		if (out.lengthSquared() < 1e-6f) out.set(0, 0.3f, 0);
		out.normalize();
		boolean beat = (level.getGameTime() / every) % 3 == 0;
		float push = (beat ? r(0.09f, 0.15f) : r(0.04f, 0.08f)) * (0.6f + 0.6f * w.bleed);
		drop(level, e.position().add(p.x, p.y, p.z).add(out.x * 0.04, out.y * 0.04, out.z * 0.04), e.getDeltaMovement().scale(0.4).add(out.x * push, out.y * push + 0.02, out.z * push).add(r(-0.012f, 0.012f), 0, r(-0.012f, 0.012f)), r(0.026f, 0.034f) + 0.016f * w.bleed, ink(Creatures.of(e)));
	}

	/** 🩸 BODIES: the pool under a body grows toward {@code most} (half its width, in blocks). */
	static void pool(ClientLevel level, BlockHitResult b, int ink, float most) {
		for (Splat s : POOLS) if (s.ink == ink && s.face == b.getDirection() && s.at.distanceToSqr(b.getLocation()) < 0.6 * 0.6) {
			s.size = Math.min(most, s.size + 0.035f);
			s.age = 0;
			return;
		}
		Splat s = new Splat();
		s.ink = ink;
		s.at = b.getLocation();
		s.face = b.getDirection();
		s.size = Math.min(most, 0.12f);
		s.grown = 0.05f;
		s.turn = R.nextInt(4);
		s.light = Gibs.light(level, s.at.add(s.face.getUnitVec3().scale(0.1)));
		POOLS.add(s);
		while (POOLS.size() > MAX_POOLS) POOLS.remove(0);
	}

	private static void splat(ClientLevel level, BlockHitResult b, float size, int ink) {
		for (Splat s : SPLATS) if (s.ink == ink && s.face == b.getDirection() && s.at.distanceToSqr(b.getLocation()) < 0.16 * 0.16) {
			// It runs together with one that is there.
			s.size = Math.min(0.42f, s.size + 0.018f);
			s.age = Math.min(s.age, STAYS / 3);
			return;
		}
		Splat s = new Splat();
		s.ink = ink;
		s.at = b.getLocation();
		s.face = b.getDirection();
		s.size = size * r(1.5f, 2.6f);
		s.grown = s.size * 0.5f;
		s.turn = R.nextInt(4);
		s.light = Gibs.light(level, s.at.add(s.face.getUnitVec3().scale(0.1)));
		SPLATS.add(s);
		while (count() > MAX && SPLATS.size() > 1) SPLATS.remove(0);
	}

	static void render(LevelRenderContext ctx) {
		if (count() == 0 && POOLS.isEmpty()) return;
		float part = ctx.levelState().worldPartialTicks;
		Vec3 cam = ctx.levelState().cameraRenderState.pos;
		IrisIds.cleared(() -> ctx.submitNodeCollector().submitCustomGeometry(ctx.poseStack(), RenderTypes.entityCutout(WoundTex.ID), (pose, vc) -> {
			int i = 0;
			for (Splat s : POOLS) {
				Vec3 at = s.at.subtract(cam);
				// Under the splats, a hair over the ground.
				Cut.decal(new Cut.Spot(at.toVector3f(), s.face.getUnitVec3().toVector3f(), 0), s.grown, s.ink == RED_INK ? WoundTex.SPLAT : WoundTex.PALE_SPLAT, s.turn, 0.0003f).draw(null, pose, vc, s.light, OverlayTexture.NO_OVERLAY, s.ink);
			}
			for (Splat s : SPLATS) {
				float size = s.grown * Mth.clamp((STAYS - s.age - part) / 60f, 0, 1);
				Vec3 at = s.at.subtract(cam);
				// Each a hair over the last, so two on one spot do not flicker.
				Cut.decal(new Cut.Spot(at.toVector3f(), s.face.getUnitVec3().toVector3f(), 0), size, s.ink == RED_INK ? WoundTex.SPLAT : WoundTex.PALE_SPLAT, s.turn, (i++ % 8) * 0.0006f).draw(null, pose, vc, s.light, OverlayTexture.NO_OVERLAY, s.ink);
			}
			for (Drop d : FALLING) {
				Vec3 at = d.was.lerp(d.at, part).subtract(cam);
				float long_ = 1 + Math.min(1.6f, (float) d.vel.length() * 4);
				Vector3f v = d.vel.lengthSqr() < 1e-6 ? new Vector3f(0, -1, 0) : d.vel.normalize().toVector3f();
				Matrix4f m = new Matrix4f().translation((float) at.x, (float) at.y, (float) at.z).rotate(new org.joml.Quaternionf().rotationTo(new Vector3f(0, 1, 0), v)).scale(d.size, d.size * long_, d.size);
				(d.ink == RED_INK ? BLOB : PALE).draw(m, pose, vc, d.light, OverlayTexture.NO_OVERLAY, d.ink);
			}
		}));
	}

	private static final Cut.Quads BLOB = Cut.box(1, 1, 1, WoundTex.FRESH, 5), PALE = Cut.box(1, 1, 1, WoundTex.PALE_FRESH, 5);
}
