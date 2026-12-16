package com.sparky.lanternring.moon;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 🌙 MOONFLIGHT2: a hard landing hits. J (15 Dec): "landing I should come down with the momentum to wipe out like 500
 * blocks in each direction ... if im that powerful at a certain point". The shock throws back and hurts what stands
 * round him ({@link MoonSettings#SHOCK}); the crater ({@link MoonSettings#CRATER}, 0 by default until his powers grow)
 * is blown out a slice at a time so even 500 blocks never stops the server.
 */
public final class MoonImpact {
	/** Blocks taken out per tick, all craters together. */
	private static final int BUDGET = 24000;
	private static final List<Crater> CRATERS = new ArrayList<>();

	private MoonImpact() {
	}

	/** He has just touched down at {@code feet}. */
	public static void hit(ServerPlayer p, ServerLevel level, Vec3 feet, boolean onMoon) {
		double r = MoonSettings.SHOCK.get();
		BlockState under = level.getBlockState(BlockPos.containing(feet).below());
		if (under.isAir()) under = (onMoon ? Blocks.GRAVEL : Blocks.DIRT).defaultBlockState();
		level.playSound(null, feet.x, feet.y, feet.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, (float) Math.min(6, 1.5 + r / 10), 0.55f);
		level.sendParticles(ParticleTypes.EXPLOSION_EMITTER, feet.x, feet.y + 0.5, feet.z, 1, 0, 0, 0, 0);
		// The dust goes out in rings as far as the shock reaches (or 48 blocks: past that nobody sees single specks).
		BlockParticleOption dust = new BlockParticleOption(ParticleTypes.BLOCK, under);
		double seen = Math.min(48, Math.max(4, r));
		for (double ring = 1.5; ring <= seen; ring += Math.max(1.5, seen / 8)) {
			int n = (int) Math.min(90, 10 + ring * 3);
			for (int i = 0; i < n; i++) {
				double a = i * Math.PI * 2 / n;
				double x = feet.x + Math.cos(a) * ring, z = feet.z + Math.sin(a) * ring;
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
				if (Math.abs(y - feet.y) < 12) level.sendParticles(dust, x, y + 0.2, z, 3, 0.3, 0.1, 0.3, 0.15);
			}
		}
		if (r > 0) shock(p, level, feet, r);
		int crater = (int) MoonSettings.CRATER.get();
		if (crater > 0) CRATERS.add(new Crater(level, BlockPos.containing(feet), crater, onMoon));
	}

	/** Everything alive in the radius but players is thrown out and up, harder near him, and hurt. */
	private static void shock(ServerPlayer p, ServerLevel level, Vec3 feet, double r) {
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(feet, feet).inflate(r, Math.max(14, r / 2), r))) {
			if (e == p || e instanceof Player || !e.isAlive()) continue;
			Vec3 away = e.position().subtract(feet);
			double d = Math.sqrt(away.x * away.x + away.z * away.z);
			if (d > r) continue;
			double k = 1 - d / r;
			Vec3 flat = d < 0.1 ? new Vec3(1, 0, 0) : new Vec3(away.x / d, 0, away.z / d);
			e.push(flat.x * 2.2 * k, 0.35 + 0.9 * k, flat.z * 2.2 * k);
			e.needsSync = true;
			e.hurtServer(level, level.damageSources().playerAttack(p), (float) (2 + 10 * k));
		}
	}

	static void tick(MinecraftServer server) {
		if (CRATERS.isEmpty()) return;
		int budget = BUDGET;
		for (var it = CRATERS.iterator(); it.hasNext() && budget > 0; ) {
			Crater c = it.next();
			if (c.level.getServer() != server) {
				it.remove();
				continue;
			}
			budget -= c.dig(budget);
			c.calm();
			if (c.done()) it.remove();
		}
	}

	/** A bowl: deepest under him (a third of its width down), nothing at the edge. */
	static double depthAt(double d, int radius) {
		double t = d / radius;
		return t >= 1 ? 0 : Math.max(2, radius * 0.32) * (1 - t * t);
	}

	private static final class Crater {
		final ServerLevel level;
		final BlockPos mid;
		final int radius, side;
		final boolean moon;
		int next;

		Crater(ServerLevel level, BlockPos mid, int radius, boolean moon) {
			this.level = level;
			this.mid = mid;
			this.radius = radius;
			this.side = radius * 2 + 1;
			this.moon = moon;
		}

		boolean done() {
			return next >= side * side;
		}

		/** Nobody inside it falls to his death on the way down into the bowl. */
		void calm() {
			for (ServerPlayer p : level.players()) if (Math.hypot(p.getX() - mid.getX(), p.getZ() - mid.getZ()) < radius + 2) p.resetFallDistance();
		}

		/** Digs columns until {@code budget} blocks are gone; returns how many it took. */
		int dig(int budget) {
			int used = 0;
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			int gx = (int) MoonSettings.GROUND_X.get(), gz = (int) MoonSettings.GROUND_Z.get();
			while (!done() && used < budget) {
				int dx = next % side - radius, dz = next / side - radius;
				next++;
				double d = Math.hypot(dx, dz);
				double deep = depthAt(d, radius);
				if (deep <= 0) continue;
				int x = mid.getX() + dx, z = mid.getZ() + dz;
				if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) continue;
				// The landing ground's base, flags and house stay standing.
				if (moon && com.sparky.lanternring.moon.life.MoonBase.covers(x - gx, z - gz)) continue;
				int bottom = (int) Math.round(mid.getY() - deep), top = Math.min(level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), mid.getY() + (int) (radius * 0.6) + 2);
				for (int y = top; y >= bottom && y > level.getMinY(); y--) {
					at.set(x, y, z);
					BlockState s = level.getBlockState(at);
					if (s.isAir() || s.getDestroySpeed(level, at) < 0 || s.hasBlockEntity()) continue;
					level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
					used++;
				}
			}
			return Math.max(1, used);
		}
	}
}
