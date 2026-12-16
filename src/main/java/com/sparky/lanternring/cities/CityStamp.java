package com.sparky.lanternring.cities;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.cities.CitySites.City;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Puts a city's plan, the land round it and the roads into each chunk as it is made. */
public final class CityStamp {
	/** A plan as the game uses it: its blocks by chunk column, {x, y, z} from the city's middle packed as in {@link Plot}. */
	public static final class Built {
		public final City city;
		public final CityPlan plan;
		private final Map<Long, Map<Long, BlockState>> columns = new HashMap<>();

		Built(City c) {
			city = c;
			plan = new CityPlan(c.seed(), c.plan(), c.cathedral(), c.materials(), c.rank(), c.lift());
			plan.plot.blocks.forEach((k, s) -> columns.computeIfAbsent(chunk(c.x() + Plot.kx(k) >> 4, c.z() + Plot.kz(k) >> 4), q -> new HashMap<>()).put(k, state(s)));
		}

		/** What the plan has at this place in the world, or null. */
		public BlockState want(int x, int y, int z) {
			Map<Long, BlockState> m = columns.get(chunk(x >> 4, z >> 4));
			return m == null ? null : m.get(Plot.key(x - city.x(), y - city.y(), z - city.z()));
		}
	}

	private static final Map<String, BlockState> STATES = new ConcurrentHashMap<>();
	private static final Map<Long, Built> BUILT = new LinkedHashMap<>(8, 0.75f, true) {
		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, Built> e) {
			return size() > 5;
		}
	};

	private CityStamp() {
	}

	private static long chunk(int x, int z) {
		return (long) x << 32 ^ z & 0xffffffffL;
	}

	public static BlockState state(String s) {
		return STATES.computeIfAbsent(s, k -> {
			try {
				return BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK, k, false).blockState();
			} catch (CommandSyntaxException e) {
				LanternRing.LOGGER.warn("A city plan names a block that isn't there: {}", k);
				return Blocks.DEEPSLATE_BRICKS.defaultBlockState();
			}
		});
	}

	public static Built get(City c) {
		synchronized (BUILT) {
			return BUILT.computeIfAbsent(c.seed() * 31 + c.key(), k -> new Built(c));
		}
	}

	public static void city(City c, WorldGenLevel level, ChunkPos chunk) {
		Built b = get(c);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		BlockState air = Blocks.AIR.defaultBlockState(), stone = Blocks.STONE.defaultBlockState();
		for (int x = chunk.getMinBlockX(); x <= chunk.getMaxBlockX(); x++) for (int z = chunk.getMinBlockZ(); z <= chunk.getMaxBlockZ(); z++) {
			int lx = x - c.x(), lz = z - c.z();
			int out = Math.max(Math.max(Math.abs(lx), Math.abs(lz)) - CityPlan.R, Math.abs(lx) + Math.abs(lz) - CityPlan.R - 40);
			if (out > CityPlan.EASE) continue;
			int ground = ground(level, p, x, z), top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
			// The city's own ground in this column: it keeps the lie of the land (CITIES2).
			int cy = c.y() + b.plan.level(lx, lz);
			if (out <= 0) {
				for (int y = cy - 6; y >= Math.max(ground, level.getMinY() + 1) && y > cy - 40; y--) level.setBlock(p.set(x, y, z), stone, 2);
				for (int y = ground + 1; y < cy - 5; y++) level.setBlock(p.set(x, y, z), stone, 2);
				for (int y = cy + 1; y <= top; y++) if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, air, 2);
				continue;
			}
			// Outside the wall the land is drawn up or down to the city's and eases back to its own.
			double t = out / (double) CityPlan.EASE, s = t * t * (3 - 2 * t);
			int want = (int) Math.round(cy - 1 + (ground - cy + 1) * s);
			BlockState skin = level.getBlockState(p.set(x, ground, z));
			if (want < ground) {
				for (int y = want + 1; y <= top; y++) if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, air, 2);
				level.setBlock(p.set(x, want, z), skin, 2);
			} else if (want > ground) {
				for (int y = ground; y < want; y++) level.setBlock(p.set(x, y, z), y < want - 3 ? stone : Blocks.DIRT.defaultBlockState(), 2);
				level.setBlock(p.set(x, want, z), skin.getFluidState().isEmpty() ? skin : Blocks.GRASS_BLOCK.defaultBlockState(), 2);
				for (int y = want + 1; y <= want + 3; y++) if (!level.getBlockState(p.set(x, y, z)).isAir()) level.setBlock(p, air, 2);
			}
		}
		Map<Long, BlockState> here = b.columns.get(chunk(chunk.getMinBlockX() >> 4, chunk.getMinBlockZ() >> 4));
		if (here == null) return;
		// Known shapes: the plan already joined its fences and turned its stairs.
		here.forEach((k, s) -> level.setBlock(p.set(c.x() + Plot.kx(k), c.y() + Plot.ky(k), c.z() + Plot.kz(k)), s, 2 | 16));
	}

	/** The land's own surface here, under any tree. */
	private static int ground(WorldGenLevel level, BlockPos.MutableBlockPos p, int x, int z) {
		int y = level.getHeight(Heightmap.Types.OCEAN_FLOOR, x, z) - 1;
		while (y > level.getMinY() + 1) {
			BlockState s = level.getBlockState(p.set(x, y, z));
			if (!s.isAir() && s.getFluidState().isEmpty() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && s.isSolidRender()) return y;
			y--;
		}
		return y;
	}

	/** A road five wide: gravel, mud and cobble worn together, planks where it meets water, milestones beside it. */
	public static void road(List<int[]> middles, City near, WorldGenLevel level, ChunkPos chunk) {
		if (middles.isEmpty()) return;
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		Map<Long, Integer> cols = new HashMap<>();
		for (int[] m : middles) for (int a = -3; a <= 3; a++) for (int b = -3; b <= 3; b++) {
			int q = a * a + b * b, x = m[0] + a, z = m[1] + b;
			if (q > 9 || x >> 4 != chunk.getMinBlockX() >> 4 || z >> 4 != chunk.getMinBlockZ() >> 4) continue;
			if (near != null && CityPlan.inside(x - near.x(), z - near.z())) continue;
			cols.merge((long) x << 32 ^ z & 0xffffffffL, m[2] % 48 == 0 && q >= 8 ? -q : q, (i, j) -> Math.abs(i) < Math.abs(j) ? i : j);
		}
		for (Map.Entry<Long, Integer> e : cols.entrySet()) {
			int x = (int) (e.getKey() >> 32), z = (int) (long) e.getKey(), q = Math.abs(e.getValue()), h = Math.floorMod(x * 734287 ^ z * 912931, 100);
			int y = ground(level, p, x, z), water = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
			boolean wet = water > y && !level.getBlockState(p.set(x, water, z)).getFluidState().isEmpty();
			if (wet) {
				level.setBlock(p.set(x, water, z), Blocks.SPRUCE_PLANKS.defaultBlockState(), 2);
				if ((h & 15) == 0) for (int k = water - 1; k > y; k--) level.setBlock(p.set(x, k, z), Blocks.SPRUCE_LOG.defaultBlockState(), 2);
				continue;
			}
			for (int k = 1; k <= 6; k++) {
				BlockState s = level.getBlockState(p.set(x, y + k, z));
				if (!s.isAir() && (q <= 5 || !s.is(BlockTags.LEAVES))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
			}
			if (q > 5 && h < 45) continue;
			BlockState s = h < 40 ? Blocks.GRAVEL.defaultBlockState() : h < 70 ? Blocks.PACKED_MUD.defaultBlockState() : h < 88 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.MUD_BRICKS.defaultBlockState();
			level.setBlock(p.set(x, y, z), s, 2);
			if (e.getValue() < 0 && h > 80) {
				level.setBlock(p.set(x, y + 1, z), Blocks.MOSSY_COBBLESTONE_WALL.defaultBlockState(), 2);
				level.setBlock(p.set(x, y + 2, z), Blocks.SOUL_LANTERN.defaultBlockState(), 2);
			}
		}
	}
}
