package com.sparky.lanternring.arena;

import com.sparky.lanternring.warren.WarrenSites;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;

/**
 * Where the T-rex arenas ({@link FossilCanyon}) are: one chance per square region at a random spot in it, like the
 * Warrens ({@link WarrenSites}) but on their own grid. A site needs land over the whole canyon (so it stays hidden
 * under the ground), land the tunnel can come up through, and no Dread Warren near (their caves would cross).
 */
public final class ArenaSites {
	/** One chance per square region this many blocks across. */
	static final int REGION = 768;
	static final float CHANCE = 0.7f;
	/** Sites keep this far from their region's edge, so an arena (tunnel included) stays inside its own region. */
	static final int MARGIN = FossilCanyon.REACH + 4;
	/** The land over the canyon must be at least this high everywhere it's sampled (the vault reaches about y 54). */
	static final int MIN_GROUND = 64;
	/** No Warren site this close to an arena's middle. */
	static final int WARREN_GAP = 420;

	/** Set by tests before a world is made: the one arena, at this {x, z}, land or not. */
	public static volatile int[] testSite;

	private static final Map<Long, Boolean> VALID = new ConcurrentHashMap<>();

	private ArenaSites() {
	}

	/** The site in region (rx, rz) as {x, z}, or null if that region has none (before the land check). */
	public static int[] site(long seed, int rx, int rz) {
		int[] t = testSite;
		if (t != null) return Math.floorDiv(t[0], REGION) == rx && Math.floorDiv(t[1], REGION) == rz ? t : null;
		RandomSource r = RandomSource.create(seed ^ (rx * 198491317L + rz * 6542989L) ^ 0x5265_7841_7265L);
		if (r.nextFloat() >= CHANCE) return null;
		int span = REGION - 2 * MARGIN;
		return new int[] {rx * REGION + MARGIN + r.nextInt(span), rz * REGION + MARGIN + r.nextInt(span)};
	}

	/** The arena site whose region holds (x, z), if there is one and it passes the land check; else null. */
	public static int[] siteAt(long seed, int x, int z, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		int rx = Math.floorDiv(x, REGION), rz = Math.floorDiv(z, REGION);
		int[] s = site(seed, rx, rz);
		if (s == null) return null;
		if (testSite != null) return s;
		long key = seed * 31 + (((long) rx) << 32 ^ (rz & 0xffffffffL));
		if (VALID.size() > 4096) VALID.clear();
		boolean ok = VALID.computeIfAbsent(key, k -> fits(seed, s, gen, random, heights));
		return ok ? s : null;
	}

	private static boolean fits(long seed, int[] s, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		for (int wx = -1; wx <= 1; wx++) {
			for (int wz = -1; wz <= 1; wz++) {
				int[] w = WarrenSites.rawSite(seed, Math.floorDiv(s[0], 512) + wx, Math.floorDiv(s[1], 512) + wz);
				if (w != null && Math.hypot(w[0] - s[0], w[1] - s[1]) < WARREN_GAP) return false;
			}
		}
		FossilCanyon a = new FossilCanyon(seed, s[0], s[1]);
		// Land over the canyon: along its line and at its walls.
		for (int u = -FossilCanyon.HALF_LEN; u <= FossilCanyon.HALF_LEN; u += 25) {
			for (double fv = -1.6; fv <= 1.6; fv += 1.6) {
				double[] p = a.floorAt(u, fv);
				if (gen.getBaseHeight((int) p[0], (int) p[2], Heightmap.Types.OCEAN_FLOOR_WG, heights, random) < MIN_GROUND) return false;
			}
		}
		// The tunnel must come out of the land before its end, and not under water.
		boolean out = false;
		for (int t = 20; t <= FossilCanyon.TUNNEL_LEN; t += 10) {
			double[] p = a.tunnelAt(t);
			int land = gen.getBaseHeight((int) p[0], (int) p[2], Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
			int top = gen.getBaseHeight((int) p[0], (int) p[2], Heightmap.Types.WORLD_SURFACE_WG, heights, random);
			if (land < p[1] + FossilCanyon.TUNNEL_H - 1) {
				out = top == land;   // dry land where it comes up
				break;
			}
		}
		return out;
	}
}
