package com.sparky.lanternring.arena;

import com.sparky.lanternring.warren.WarrenLair;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntBinaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Carves one chunk's part of a {@link FossilCanyon} as the chunk is decorated: air, the stream, the bones, and a
 * lining 2 blocks deep round the air in the canyon's banded rock (sand on the floor), which also seals any water or
 * lava the carving would open onto.
 */
public final class FossilCanyonCarve {
	/** Chunks that carved part of an arena since start-up (for tests). */
	public static final AtomicLong CHUNKS = new AtomicLong();
	private static final Map<Long, FossilCanyon> CACHE = new ConcurrentHashMap<>();
	private static final BlockState[] BANDS = {Blocks.TERRACOTTA.defaultBlockState(), Blocks.DYED_TERRACOTTA.orange().defaultBlockState(),
			Blocks.RED_SANDSTONE.defaultBlockState(), Blocks.DYED_TERRACOTTA.white().defaultBlockState(), Blocks.TERRACOTTA.defaultBlockState(),
			Blocks.DYED_TERRACOTTA.brown().defaultBlockState()};
	private static final int HALO = 2, SIDE = 16 + 2 * HALO;

	private FossilCanyonCarve() {
	}

	/** The arena at a site (cached). */
	public static FossilCanyon get(long seed, int[] site) {
		long key = seed * 961 + (((long) site[0]) << 32 ^ (site[1] & 0xffffffffL));
		if (CACHE.size() > 64) CACHE.clear();
		return CACHE.computeIfAbsent(key, k -> new FossilCanyon(seed, site[0], site[1]));
	}

	public static void carve(FossilCanyon a, WorldGenLevel level, ChunkPos chunk) {
		int x0 = chunk.getMinBlockX(), z0 = chunk.getMinBlockZ();
		if (Math.abs(x0 + 8 - a.cx) > FossilCanyon.REACH + 16 || Math.abs(z0 + 8 - a.cz) > FossilCanyon.REACH + 16) return;
		boolean near = false;
		for (int i = 0; i < 16 && !near; i += 3) for (int k = 0; k < 16 && !near; k += 3) near = a.columnNear(x0 + i, z0 + k);
		if (!near && !a.columnNear(x0 + 15, z0 + 15)) return;
		// Land heights round the chunk (its halo included), read once.
		int[] tops = new int[SIDE * SIDE];
		int maxTop = Integer.MIN_VALUE;
		for (int i = 0; i < SIDE; i++) {
			for (int k = 0; k < SIDE; k++) {
				int t = level.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x0 - HALO + i, z0 - HALO + k) - 1;
				tops[i * SIDE + k] = t;
				maxTop = Math.max(maxTop, t);
			}
		}
		IntBinaryOperator surface = (x, z) -> tops[(x - x0 + HALO) * SIDE + (z - z0 + HALO)];
		int lo = Math.max(a.minY(), level.getMinY() + 2);
		int hi = Math.min(Math.max(a.vaultTop(), Math.min(maxTop + 4, a.tunnelTop())), level.getMaxY() - 1);
		int ny = hi - lo + 1;
		List<double[]> bones = a.bonesNear(x0, z0, HALO + 1);
		byte[] kind = new byte[SIDE * SIDE * ny];
		boolean any = false;
		for (int i = 0; i < SIDE; i++) {
			for (int k = 0; k < SIDE; k++) {
				int x = x0 - HALO + i, z = z0 - HALO + k;
				if (!a.columnNear(x, z)) continue;
				for (int y = lo; y <= hi; y++) {
					int c = a.kind(x, y, z, surface, bones);
					kind[(i * SIDE + k) * ny + (y - lo)] = (byte) c;
					any |= c != FossilCanyon.LEAVE && i >= HALO && i < 16 + HALO && k >= HALO && k < 16 + HALO;
				}
			}
		}
		if (!any) return;
		CHUNKS.incrementAndGet();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		BlockState air = Blocks.AIR.defaultBlockState(), caveAir = Blocks.CAVE_AIR.defaultBlockState();
		BlockState water = Blocks.WATER.defaultBlockState(), bone = Blocks.BONE_BLOCK.defaultBlockState();
		for (int i = HALO; i < 16 + HALO; i++) {
			for (int k = HALO; k < 16 + HALO; k++) {
				int x = x0 - HALO + i, z = z0 - HALO + k, base = (i * SIDE + k) * ny, top = tops[i * SIDE + k];
				for (int y = lo; y <= hi; y++) {
					int c = kind[base + y - lo];
					pos.set(x, y, z);
					BlockState here = level.getBlockState(pos);
					if (here.is(BlockTags.FEATURES_CANNOT_REPLACE)) continue;
					if (c == FossilCanyon.AIR) {
						level.setBlock(pos, y > top - 2 ? air : caveAir, 2);
					} else if (c == FossilCanyon.WATER) {
						level.setBlock(pos, water, 2);
					} else if (c == FossilCanyon.BONE) {
						level.setBlock(pos, bone, 2);
					} else if (nearOpen(kind, i, k, y - lo, ny)) {
						boolean fluid = !here.getFluidState().isEmpty();
						if (!fluid && !(y <= a.vaultTop() && WarrenLair.isRock(here))) continue;
						level.setBlock(pos, lining(a, x, y, z, kind, i, k, y - lo, ny), 2);
					}
				}
			}
		}
	}

	/** True if air or water lies within {@link #HALO} blocks (a cube) of grid cell (i, j, k). */
	private static boolean nearOpen(byte[] kind, int i, int k, int j, int ny) {
		for (int di = -HALO; di <= HALO; di++) {
			for (int dk = -HALO; dk <= HALO; dk++) {
				int base = ((i + di) * SIDE + k + dk) * ny;
				for (int dj = -HALO; dj <= HALO; dj++) {
					int jj = j + dj;
					if (jj < 0 || jj >= ny) continue;
					int c = kind[base + jj];
					if (c == FossilCanyon.AIR || c == FossilCanyon.WATER) return true;
				}
			}
		}
		return false;
	}

	/** Sand on the floor, the canyon's colour bands in the walls (a band every 3 blocks), a few old bones. */
	private static BlockState lining(FossilCanyon a, int x, int y, int z, byte[] kind, int i, int k, int j, int ny) {
		int above = j + 1 < ny ? kind[(i * SIDE + k) * ny + j + 1] : FossilCanyon.LEAVE;
		double u = a.u(x + 0.5, z + 0.5);
		long h = a.hash(x, y, z);
		if ((above == FossilCanyon.AIR || above == FossilCanyon.WATER) && Math.abs(u) <= FossilCanyon.HALF_LEN && y <= a.floor(u) + 1) {
			if ((h & 1023) < 6) return Blocks.BONE_BLOCK.defaultBlockState();
			return (h & 1023) < 60 ? Blocks.COARSE_DIRT.defaultBlockState() : Blocks.SAND.defaultBlockState();
		}
		return BANDS[Math.floorMod(Math.floorDiv(y, 3), BANDS.length)];
	}
}
