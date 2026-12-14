package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.moon.MoonBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The moon suit's helmet: with a pick in hand it looks for ore round its wearer and throws a few sparks toward the nearest. */
final class OreSense {
	private static final int REACH = 9;

	private OreSense() {
	}

	private static boolean worth(BlockState s) {
		return s.is(MoonGear.STAR_ORE) || s.is(MoonGear.MOONSTONE_ORE) || s.is(MoonBlocks.HELIUM_ORE) || s.is(MoonBlocks.IRON_ORE);
	}

	/** The nearest ore, the rare ones counting as nearer than they are. */
	static BlockPos nearest(ServerLevel level, BlockPos from) {
		BlockPos best = null;
		double least = 1e9;
		for (BlockPos p : BlockPos.betweenClosed(from.offset(-REACH, -REACH, -REACH), from.offset(REACH, REACH, REACH))) {
			double d = Math.sqrt(p.distSqr(from));
			if (d > REACH || d >= least + 4) continue;
			BlockState s = level.getBlockState(p);
			if (!worth(s)) continue;
			if (s.is(MoonBlocks.IRON_ORE)) d += 4;
			if (d >= least) continue;
			least = d;
			best = p.immutable();
		}
		return best;
	}

	static void point(ServerPlayer p) {
		ServerLevel level = p.level();
		BlockPos ore = nearest(level, p.blockPosition().above());
		if (ore == null) return;
		Vec3 eye = p.getEyePosition().add(0, -0.35, 0), way = Vec3.atCenterOf(ore).subtract(eye);
		double d = way.length();
		way = way.normalize();
		for (int i = 0; i < 5; i++) {
			Vec3 q = eye.add(way.scale(Math.min(d, 0.9 + i * 0.35)));
			level.sendParticles(p, ParticleTypes.ELECTRIC_SPARK, false, false, q.x, q.y, q.z, 1, 0, 0, 0, 0);
		}
		p.level().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_CLUSTER_HIT, SoundSource.PLAYERS, 0.35f, (float) (1.9 - d * 0.1));
	}
}
