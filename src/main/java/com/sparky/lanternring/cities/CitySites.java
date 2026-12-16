package com.sparky.lanternring.cities;

import com.sparky.lanternring.arena.ArenaSites;
import com.sparky.lanternring.warren.WarrenSites;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/**
 * Where the cities are, and the roads between them: one chance per square region, on dry land that is nearly level, clear
 * of Dread Warrens and T-rex arenas. Everything follows from the world's seed, so every chunk agrees without asking.
 */
public final class CitySites {
	/**
	 * One city: its middle, the height of its paving, which plan, whether it has a cathedral (1 in 6), its look (0 dark, 1 cold,
	 * 2 hot), its rank (0 a poor stockaded town to 3 a rich walled one) and the land's heights under it (see {@link CityPlan#GRID}).
	 */
	public record City(int x, int y, int z, int plan, boolean cathedral, int look, long seed, int rank, int[] lift) {
		Builds.Look materials() {
			return look == 1 ? Builds.COLD : look == 2 ? Builds.HOT : Builds.DARK;
		}

		public long key() {
			return (long) x << 32 ^ z & 0xffffffffL;
		}
	}

	/** Blocks across one region, the chance it has a city, and how uneven the ground under one may be. */
	static final int REGION = 1280, MARGIN = CityPlan.R + CityPlan.EASE + 8, ROUGH = 34;
	static final float CHANCE = 0.9f;

	/** Set by tests before a world is made: the one city, at {x, y, z, plan, cathedral 1/0, look[, rank]}; land or not. */
	public static volatile int[] testCity;

	private static final Map<Long, Optional<City>> KNOWN = new ConcurrentHashMap<>();
	private static final Map<Long, Map<Long, List<int[]>>> ROADS = new ConcurrentHashMap<>();

	private CitySites() {
	}

	/** The city of region (rx, rz), or null. */
	public static City in(long seed, int rx, int rz, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		int[] t = testCity;
		if (t != null) return Math.floorDiv(t[0], REGION) == rx && Math.floorDiv(t[2], REGION) == rz ? new City(t[0], t[1], t[2], t[3], t[4] == 1, t[5], 11 + t[3], t.length > 6 ? t[6] : 1, null) : null;
		if (KNOWN.size() > 4096) KNOWN.clear();
		return KNOWN.computeIfAbsent(seed * 31 + ((long) rx << 32 ^ rz & 0xffffffffL), k -> Optional.ofNullable(find(seed, rx, rz, gen, random, heights))).orElse(null);
	}

	/** The city whose wall or eased land reaches (x, z), or null. */
	public static City at(long seed, int x, int z, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		City c = in(seed, Math.floorDiv(x, REGION), Math.floorDiv(z, REGION), gen, random, heights);
		return c != null && Math.abs(x - c.x) <= MARGIN + 8 && Math.abs(z - c.z) <= MARGIN + 8 ? c : null;
	}

	/** Tries a few spots in the region and takes the most level one that is dry all over. */
	private static City find(long seed, int rx, int rz, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		RandomSource r = RandomSource.create(seed ^ (rx * 341873128712L + rz * 132897987541L) ^ 0x6369_7469_6573L);
		if (r.nextFloat() >= CHANCE) return null;
		int bestRough = ROUGH + 1, bx = 0, bz = 0, by = 0;
		for (int t = 0; t < 24 && bestRough > 9; t++) {
			int x = rx * REGION + MARGIN + r.nextInt(REGION - 2 * MARGIN), z = rz * REGION + MARGIN + r.nextInt(REGION - 2 * MARGIN), n = 0;
			int[] h = new int[25];
			boolean dry = clear(seed, x, z);
			for (int i = -2; i <= 2 && dry; i++) for (int j = -2; j <= 2 && dry; j++) {
				h[n] = gen.getBaseHeight(x + i * 30, z + j * 30, Heightmap.Types.OCEAN_FLOOR_WG, heights, random);
				dry = h[n] > gen.getSeaLevel() && gen.getBaseHeight(x + i * 30, z + j * 30, Heightmap.Types.WORLD_SURFACE_WG, heights, random) == h[n];
				n++;
			}
			if (!dry) continue;
			Arrays.sort(h);
			if (h[23] - h[1] >= bestRough) continue;
			bestRough = h[23] - h[1];
			bx = x;
			bz = z;
			by = h[12] - 1;
		}
		if (bestRough > ROUGH) return null;
		Climate.TargetPoint land = random.createClimateSampler(SamplerContext.EMPTY_UNCACHED).sample(bx >> 2, by >> 2, bz >> 2);
		float warm = Climate.unquantizeCoord(land.temperature());
		int plan = r.nextInt(3);
		boolean cathedral = r.nextInt(6) == 0;
		long citySeed = r.nextLong();
		// Most towns are middling; a few are poor, a few rich. A cathedral town is never poor.
		int q = r.nextInt(100), rank = q < 28 ? 0 : q < 62 ? 1 : q < 88 ? 2 : 3;
		if (cathedral) rank = Math.max(rank, 2);
		int[] lift = new int[CityPlan.GRID * CityPlan.GRID];
		for (int i = 0; i < CityPlan.GRID; i++) for (int j = 0; j < CityPlan.GRID; j++) {
			int sx = bx - 64 + i * CityPlan.STEP, sz = bz - 64 + j * CityPlan.STEP;
			lift[i * CityPlan.GRID + j] = gen.getBaseHeight(sx, sz, Heightmap.Types.OCEAN_FLOOR_WG, heights, random) - 1 - by;
		}
		return new City(bx, by, bz, plan, cathedral, warm < -0.35f ? 1 : warm > 0.5f ? 2 : 0, citySeed, rank, lift);
	}

	private static boolean clear(long seed, int x, int z) {
		for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
			int[] w = WarrenSites.rawSite(seed, Math.floorDiv(x, 512) + a, Math.floorDiv(z, 512) + b);
			if (w != null && Math.hypot(w[0] - x, w[1] - z) < 190) return false;
			int[] t = ArenaSites.testSite == null ? ArenaSites.site(seed, Math.floorDiv(x, 768) + a, Math.floorDiv(z, 768) + b) : null;
			if (t != null && Math.hypot(t[0] - x, t[1] - z) < 330) return false;
		}
		return true;
	}

	// ---- roads --------------------------------------------------------------------------------------------------------

	/** Road middles {x, z} that fall in or next to this chunk: each city is joined to the next one east and the next one south. */
	public static List<int[]> roads(long seed, int cx, int cz, ChunkGenerator gen, RandomState random, LevelHeightAccessor heights) {
		if (testCity != null) return List.of();
		int rx = Math.floorDiv(cx * 16 + 8, REGION), rz = Math.floorDiv(cz * 16 + 8, REGION);
		List<int[]> out = null;
		for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
			int qx = rx + a, qz = rz + b;
			if (ROADS.size() > 512) ROADS.clear();
			long id = seed * 31 + ((long) qx << 32 ^ qz & 0xffffffffL);
			Map<Long, List<int[]>> m = ROADS.get(id);
			if (m == null) {
				m = new HashMap<>();
				City from = in(seed, qx, qz, gen, random, heights);
				if (from != null) {
					road(m, from, in(seed, qx + 1, qz, gen, random, heights), 2);
					road(m, from, in(seed, qx, qz + 1, gen, random, heights), 0);
				}
				ROADS.put(id, m);
			}
			List<int[]> here = m.get((long) cx << 32 ^ cz & 0xffffffffL);
			if (here == null) continue;
			if (out == null) out = new ArrayList<>();
			out.addAll(here);
		}
		return out == null ? List.of() : out;
	}

	/** From one gate of a to the west gate of b, wandering a little as old roads do. Filed under every chunk it touches. */
	private static void road(Map<Long, List<int[]>> m, City a, City b, int gate) {
		if (b == null) return;
		int[] g = CityPlan.gate(a.seed, a.plan, gate), h = CityPlan.gate(b.seed, b.plan, 1);
		double x0 = a.x + g[0] + g[2] * 2, z0 = a.z + g[1] + g[3] * 2, x3 = b.x + h[0] - 2, z3 = b.z + h[1], far = Math.hypot(x3 - x0, z3 - z0) * 0.4;
		double x1 = x0 + g[2] * far, z1 = z0 + g[3] * far, x2 = x3 - far, z2 = z3;
		Random r = new Random(a.seed ^ b.seed);
		double w1 = r.nextDouble() * 6, w2 = r.nextDouble() * 6;
		int n = (int) (far * 4);
		for (int i = 0; i <= n; i++) {
			double t = i / (double) n, u = 1 - t, ends = Math.min(1, Math.min(t, u) * n / 60.0);
			double x = u * u * u * x0 + 3 * u * u * t * x1 + 3 * u * t * t * x2 + t * t * t * x3, z = u * u * u * z0 + 3 * u * u * t * z1 + 3 * u * t * t * z2 + t * t * t * z3;
			x += ends * (Math.sin(i * 0.021 + w1) * 7 + Math.sin(i * 0.06 + w2) * 2);
			z += ends * (Math.cos(i * 0.019 + w2) * 7 + Math.cos(i * 0.055 + w1) * 2);
			int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
			for (int c = bx - 3 >> 4; c <= bx + 3 >> 4; c++) for (int d = bz - 3 >> 4; d <= bz + 3 >> 4; d++) {
				m.computeIfAbsent((long) c << 32 ^ d & 0xffffffffL, k -> new ArrayList<>()).add(new int[] {bx, bz, i});
			}
		}
	}
}
