package com.sparky.lanternring.doom;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * 🎭 DOOMGAME (J, 15-16 Dec: "beams cut ravines"): where a Doom beam lands, the server cuts the ground away in columns
 * as wide as the ravine setting (3), straight down until it opens into a cave or reaches the depth (34). Each column is
 * cut from the top a few blocks a tick (the cut rate is shared by every beam in the world), so the ravine follows the
 * beam as it moves. Sand and gravel fall by themselves; the lips crumble in as falling blocks; part of the floor is
 * left molten (magma) and cools to blackstone. Every player sees it: it is the world itself.
 */
public final class DoomCut {
	private static final class Column {
		final ResourceKey<Level> dim;
		final int x, z, top, bottom, sideX, sideZ;
		final @Nullable Entity owner;
		int y, air;

		Column(ResourceKey<Level> dim, int x, int z, int top, int bottom, int sideX, int sideZ, @Nullable Entity owner) {
			this.dim = dim;
			this.x = x;
			this.z = z;
			this.top = top;
			this.bottom = bottom;
			this.sideX = sideX;
			this.sideZ = sideZ;
			this.owner = owner;
			this.y = top;
		}
	}

	private record Cooling(ResourceKey<Level> dim, BlockPos pos, long at) {
	}

	private static final Deque<Column> QUEUE = new ArrayDeque<>();
	/** The deepest bottom already queued per column, so a beam held still does not queue the same column again. */
	private static final Map<Long, Integer> PLANNED = new HashMap<>();
	private static final List<Cooling> COOLING = new ArrayList<>();
	/** Blocks cut since the server started (the test reads it). */
	public static long cutCount;

	private DoomCut() {
	}

	private static long key(ResourceKey<Level> dim, int x, int z) {
		return ((long) dim.hashCode() * 31 + x) * 0x9E3779B97F4A7C15L ^ z;
	}

	/**
	 * Queues the ravine at a beam's landing point. dir is the beam's way; the ravine runs across it (width) and down
	 * (depth). The owner (a player) must be allowed to change the world there; null for the boss.
	 */
	public static void cut(ServerLevel level, Vec3 hit, Vec3 dir, int width, int depth, @Nullable Entity owner) {
		Vec3 flat = new Vec3(dir.x, 0, dir.z);
		if (flat.lengthSqr() < 1e-4) flat = new Vec3(1, 0, 0);
		flat = flat.normalize();
		// Across the beam, so the cut is width wide as the beam sweeps.
		double sx = -flat.z, sz = flat.x;
		int top = Mth.floor(hit.y + 0.02) + 1;
		int bottom = Math.max(level.getMinY() + 1, top - 1 - depth);
		double half = (width - 1) / 2.0;
		for (int k = 0; k < width; k++) {
			double o = k - half;
			int x = Mth.floor(hit.x + sx * o), z = Mth.floor(hit.z + sz * o);
			long id = key(level.dimension(), x, z);
			Integer had = PLANNED.get(id);
			if (had != null && had <= bottom) continue;
			PLANNED.put(id, bottom);
			int side = (int) Math.signum(Math.round(o));
			QUEUE.add(new Column(level.dimension(), x, z, top, bottom, side * (int) Math.round(sx), side * (int) Math.round(sz), owner));
		}
	}

	/** Every tick: cut up to the cut rate's worth of blocks, oldest column first. */
	public static void tick(MinecraftServer server) {
		int budget = DoomTuning.CUT_RATE.i();
		while (budget > 0 && !QUEUE.isEmpty()) {
			Column c = QUEUE.peek();
			ServerLevel level = server.getLevel(c.dim);
			if (level == null) {
				QUEUE.poll();
				continue;
			}
			budget -= step(level, c, budget);
			if (c.y < c.bottom || c.air < 0) {
				QUEUE.poll();
				finish(level, c);
			}
		}
		if (PLANNED.size() > 20000 && QUEUE.isEmpty()) PLANNED.clear();
		long now = server.overworld().getGameTime();
		for (Iterator<Cooling> it = COOLING.iterator(); it.hasNext(); ) {
			Cooling c = it.next();
			if (c.at > now) continue;
			it.remove();
			ServerLevel level = server.getLevel(c.dim);
			if (level != null && level.isLoaded(c.pos) && level.getBlockState(c.pos).is(Blocks.MAGMA_BLOCK)) level.setBlock(c.pos, Blocks.BLACKSTONE.defaultBlockState(), Block.UPDATE_ALL);
		}
	}

	/** Cuts down one column; returns the blocks spent. A cave (two air blocks under the cut) ends it: air < 0. */
	private static int step(ServerLevel level, Column c, int budget) {
		int spent = 0;
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		while (spent < budget && c.y >= c.bottom) {
			pos.set(c.x, c.y, c.z);
			if (!level.isLoaded(pos)) {
				c.y = c.bottom - 1;
				break;
			}
			BlockState s = level.getBlockState(pos);
			c.y--;
			if (s.isAir()) {
				// Two air blocks in a row once under the top layers: the ravine has opened into a cave.
				if (++c.air >= 2 && c.top - c.y > 3) {
					c.air = -1;
					break;
				}
				continue;
			}
			c.air = 0;
			spent++;
			if (!cuttable(level, pos, s, c.owner)) {
				if (s.getDestroySpeed(level, pos) < 0) {
					c.air = -1; // bedrock and the like end the column
					break;
				}
				continue;
			}
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			cutCount++;
			if (level.getRandom().nextInt(5) == 0) {
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), c.x + 0.5, c.y + 1.5, c.z + 0.5, 4, 0.3, 0.3, 0.3, 0.05);
			}
			if (level.getRandom().nextInt(14) == 0) {
				level.sendParticles(ParticleTypes.LAVA, c.x + 0.5, c.y + 1.5, c.z + 0.5, 1, 0.2, 0.2, 0.2, 0);
				level.sendParticles(ParticleTypes.LARGE_SMOKE, c.x + 0.5, c.y + 1.5, c.z + 0.5, 2, 0.3, 0.3, 0.3, 0.02);
			}
		}
		return Math.max(1, spent);
	}

	static boolean cuttable(ServerLevel level, BlockPos pos, BlockState s, @Nullable Entity owner) {
		if (s.isAir() || s.getDestroySpeed(level, pos) < 0) return false;
		if (s.hasBlockEntity()) return false;
		if (owner != null && !level.mayInteract(owner, pos)) return false;
		return true;
	}

	/** The column is done: a share of the floor left molten, and the lips beside it crumble in. */
	private static void finish(ServerLevel level, Column c) {
		int floorY = c.air < 0 ? c.y : c.bottom - 1;
		BlockPos floor = new BlockPos(c.x, floorY, c.z);
		BlockState fs = level.getBlockState(floor);
		if (!fs.isAir() && cuttable(level, floor, fs, c.owner) && level.getRandom().nextDouble() < DoomTuning.MOLTEN.get()) {
			level.setBlock(floor, Blocks.MAGMA_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
			COOLING.add(new Cooling(c.dim, floor, level.getServer().overworld().getGameTime() + DoomTuning.COOL.ticks()));
		}
		if (c.sideX != 0 || c.sideZ != 0) crumble(level, c);
		if (level.getRandom().nextInt(3) == 0) level.playSound(null, c.x + 0.5, c.top - 1, c.z + 0.5, SoundEvents.BASALT_BREAK, SoundSource.BLOCKS, 1.2f, 0.6f + level.getRandom().nextFloat() * 0.3f);
	}

	/** The outer columns' neighbours: the top few blocks of the lip break off and fall into the ravine. */
	private static void crumble(ServerLevel level, Column c) {
		if (!DoomTuning.LOOSE.on()) return;
		int lx = c.x + c.sideX, lz = c.z + c.sideZ;
		for (int y = c.top + 1; y >= c.top - 3; y--) {
			BlockPos p = new BlockPos(lx, y, lz);
			BlockState s = level.getBlockState(p);
			if (s.isAir() || !cuttable(level, p, s, c.owner) || !s.isCollisionShapeFullBlock(level, p)) continue;
			if (level.getRandom().nextDouble() >= DoomTuning.CRUMBLE.get()) continue;
			FallingBlockEntity f = FallingBlockEntity.fall(level, p, s);
			f.disableDrop();
			f.setDeltaMovement(-c.sideX * 0.18, 0.05, -c.sideZ * 0.18);
			f.needsSync = true;
		}
	}

	/** Queued columns (the test reads it). */
	public static int queued() {
		return QUEUE.size();
	}

	static void clear() {
		QUEUE.clear();
		PLANNED.clear();
		COOLING.clear();
	}
}
