package com.sparky.lanternring.body;

import com.sparky.lanternring.wound.Ballistics;
import com.sparky.lanternring.wound.BlockKind;
import com.sparky.lanternring.wound.BodyMap;
import com.sparky.lanternring.wound.WoundNet;
import com.sparky.lanternring.wound.WoundRules;
import java.util.List;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🩸 BODIES (J, note 68: "if i shoot a skeleton skull with rounds powerful enough it becomes like a fragment cluster ... white
 * pellet fragments that get embedded into whatevers behind it"): a burst skull's splinters. Each flies on in a cone about the
 * round's line, up to ten blocks, and sticks in the first thing it meets: a hole and a white chip in a block, a small wound
 * in a body.
 */
public final class Fragments {
	public static final double REACH = 10, CONE = 20;

	private Fragments() {
	}

	/** {@code n} splinters from {@code at} along {@code dir}, each {@code force} strong (a 1911 up close is 1). Returns how many met something. */
	public static int spray(ServerLevel level, ServerPlayer shooter, Entity from, Vec3 at, Vec3 dir, int n, double force) {
		var bone = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState());
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 1.4f, 1.3f);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SKELETON_HURT, SoundSource.HOSTILE, 0.8f, 0.6f);
		int met = 0;
		for (int i = 0; i < n; i++) {
			Vec3 d = Ballistics.stray(level.getRandom(), dir, CONE);
			// White chips in the air along the way.
			for (int k = 0; k < 3; k++) level.sendParticles(bone, at.x, at.y, at.z, 0, d.x, d.y + 0.05, d.z, 0.9 + level.getRandom().nextDouble() * 0.7);
			if (one(level, shooter, from, at, d, force)) met++;
		}
		return met;
	}

	private static boolean one(ServerLevel level, ServerPlayer shooter, Entity from, Vec3 at, Vec3 d, double force) {
		Vec3 far = at.add(d.scale(REACH));
		BlockHitResult wall = level.clip(new ClipContext(at, far, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from));
		Vec3 reach = wall.getType() == HitResult.Type.BLOCK ? wall.getLocation() : far;
		Entity best = null;
		List<BodyMap.Hit> hits = List.of();
		double near = Double.MAX_VALUE;
		for (Entity e : level.getEntities(from, new AABB(at, reach).inflate(3), x -> x instanceof LivingEntity l && (l.isAlive() || Corpses.is(l)) && x != shooter)) {
			List<BodyMap.Hit> t = BodyMap.trace(e, at, reach);
			if (!t.isEmpty() && t.get(0).in().distanceTo(at) < near) {
				near = t.get(0).in().distanceTo(at);
				best = e;
				hits = t;
			}
		}
		if (best instanceof LivingEntity l) {
			WoundRules.hit(level, shooter, l, hits.get(0), d, force, force, 0.6);
			return true;
		}
		if (wall.getType() != HitResult.Type.BLOCK) return false;
		var s = level.getBlockState(wall.getBlockPos());
		WoundNet.around(level, wall.getLocation(), 72, new WoundNet.Hole(wall.getBlockPos(), wall.getDirection().get3DDataValue(), wall.getLocation(), d, BlockKind.of(s).ordinal(), 0.45f, false));
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BONE_BLOCK.defaultBlockState()), wall.getLocation().x, wall.getLocation().y, wall.getLocation().z, 3, 0.02, 0.02, 0.02, 0.05);
		return true;
	}
}
