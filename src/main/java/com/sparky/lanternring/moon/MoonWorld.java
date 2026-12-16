package com.sparky.lanternring.moon;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;

/** The moon as a world: which dimension it is, its biomes and the blocks of its ground (all from {@link MoonTerrain}). */
public final class MoonWorld {
	public static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, LanternRing.id("moon"));
	public static final int MIN_Y = -64, HEIGHT = 320;

	private MoonWorld() {
	}

	static void init() {
		Registry.register(BuiltInRegistries.CHUNK_GENERATOR, LanternRing.id("moon"), Generator.CODEC);
		Registry.register(BuiltInRegistries.BIOME_SOURCE, LanternRing.id("moon"), Biomes.CODEC);
	}

	public static boolean is(Level level) {
		return level != null && level.dimension() == MOON;
	}

	private static ResourceKey<Biome> biome(String name) {
		return ResourceKey.create(Registries.BIOME, LanternRing.id(name));
	}

	/** Highlands, dark seas, and the lava tubes under both. */
	public static final class Biomes extends BiomeSource {
		public static final ResourceKey<Biome> HIGHLANDS = biome("moon_highlands"), SEA = biome("moon_sea"), TUBES = biome("moon_tubes");
		public static final MapCodec<Biomes> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				RegistryOps.<Biome, Biomes>retrieveElement(HIGHLANDS), RegistryOps.<Biome, Biomes>retrieveElement(SEA),
				RegistryOps.<Biome, Biomes>retrieveElement(TUBES)).apply(i, Biomes::new));

		private final Holder<Biome> highlands, sea, tubes;

		Biomes(Holder<Biome> highlands, Holder<Biome> sea, Holder<Biome> tubes) {
			this.highlands = highlands;
			this.sea = sea;
			this.tubes = tubes;
		}

		@Override
		protected MapCodec<? extends BiomeSource> codec() {
			return CODEC;
		}

		@Override
		protected Stream<Holder<Biome>> collectPossibleBiomes() {
			return Stream.of(highlands, sea, tubes);
		}

		@Override
		public BiomeResolver createResolver(Climate.Sampler sampler) {
			return (x, y, z) -> pick(y, MoonTerrain.at(QuartPos.toBlock(x) + 2, QuartPos.toBlock(z) + 2));
		}

		@Override
		public BiomeResolver createResolverForChunk(Climate.Sampler sampler, int x0, int y0, int z0, int sx, int sy, int sz) {
			java.util.Map<Long, MoonTerrain.Column> columns = new java.util.HashMap<>();
			return (x, y, z) -> pick(y, columns.computeIfAbsent((long) x << 32 | z & 0xffffffffL,
					k -> MoonTerrain.at(QuartPos.toBlock(x) + 2, QuartPos.toBlock(z) + 2)));
		}

		private Holder<Biome> pick(int qy, MoonTerrain.Column c) {
			if (QuartPos.toBlock(qy) < c.height - 14) return tubes;
			return c.mare > 0.5 ? sea : highlands;
		}
	}

	/** Fills chunks from the maths; the biomes add nothing but their mobs. */
	public static final class Generator extends ChunkGenerator {
		public static final MapCodec<Generator> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
				BiomeSource.CODEC.fieldOf("biome_source").forGetter(g -> g.biomeSource)).apply(i, Generator::new));

		Generator(BiomeSource biomes) {
			super(biomes);
		}

		@Override
		protected MapCodec<? extends ChunkGenerator> codec() {
			return CODEC;
		}

		/** The block at a height of a column. */
		static BlockState block(MoonTerrain.Column c, int x, int y, int z) {
			int top = (int) Math.round(c.height);
			if (y <= MIN_Y + (MoonTerrain.hash(x, z, 900 + y) & 1)) return Blocks.BEDROCK.defaultBlockState();
			if (c.tubeSize > 0) {
				double dy = (y + 0.5 - c.tubeY) / 0.85;
				if (Math.abs(dy) < c.tubeSize && y > c.tubeY - 5.5) return y > top ? null : Blocks.CAVE_AIR.defaultBlockState();
				if (c.skylight && y > c.tubeY) return y > top ? null : Blocks.CAVE_AIR.defaultBlockState();
			}
			if (y > top) return null;
			double grain = MoonTerrain.rnd(x, z, 901);
			// Dust lies in drifts, not in specks: the edges break up by a block or two only.
			double drift = MoonTerrain.noise(x / 13.0, z / 13.0, 902) + 0.5 * MoonTerrain.noise(x / 5.0, z / 5.0, 903);
			boolean sea = c.mare + drift * 0.3 > 0.5;
			int dust = sea ? (drift > 0.62 ? 1 : 0) : c.tone > 0.28 ? 1 : 3 + (int) (grain * 2);
			if (top - y < dust) return MoonBlocks.DUST.defaultBlockState();
			if (sea ? top - y < 14 : c.tubeSize > 0 && Math.abs(y - c.tubeY) < c.tubeSize + 3) return MoonBlocks.SEA_ROCK.defaultBlockState();
			return MoonBlocks.ROCK.defaultBlockState();
		}

		@Override
		public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk, Blender blender, RandomState random, StructureManager structures,
				BiomeManager biomes, WorldGenRegion region, Set<Holder<Biome>> set) {
			Heightmap floor = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.OCEAN_FLOOR_WG);
			Heightmap surface = chunk.getOrCreateHeightmapUnprimed(Heightmap.Types.WORLD_SURFACE_WG);
			BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
			int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
			for (int x = x0; x < x0 + 16; x++) {
				for (int z = z0; z < z0 + 16; z++) {
					MoonTerrain.Column c = MoonTerrain.at(x, z);
					int top = (int) Math.round(c.height);
					for (int y = MIN_Y; y <= top; y++) {
						BlockState s = block(c, x, y, z);
						if (s == null) continue;
						chunk.setBlockState(at.set(x, y, z), s);
						floor.update(x & 15, y, z & 15, s);
						surface.update(x & 15, y, z & 15, s);
					}
				}
			}
			ores(chunk, at, x0, z0);
			com.sparky.lanternring.moon.life.MoonPlaces.build(chunk, x0, z0);
			return CompletableFuture.completedFuture(chunk);
		}

		/** Veins: meteor iron high up, helium crystal deep and by the tubes, ice only where the sun never comes. */
		private static void ores(ChunkAccess chunk, BlockPos.MutableBlockPos at, int x0, int z0) {
			int salt = 1000;
			for (int i = 0; i < 12; i++) vein(chunk, at, x0, z0, salt++, -50, 92, 7, MoonBlocks.IRON_ORE.defaultBlockState());
			for (int i = 0; i < 9; i++) vein(chunk, at, x0, z0, salt++, -58, 44, 5, MoonBlocks.HELIUM_ORE.defaultBlockState());
			for (int i = 0; i < 4; i++) vein(chunk, at, x0, z0, salt++, 8, 46, 14, MoonBlocks.ICE.defaultBlockState());
			for (int i = 0; i < 5; i++) vein(chunk, at, x0, z0, salt++, -56, 70, 4, com.sparky.lanternring.moon.life.MoonGear.MOONSTONE_ORE.defaultBlockState());
			if (MoonTerrain.rnd(x0, z0, 960) < 0.3) vein(chunk, at, x0, z0, salt++, -60, -10, 3, com.sparky.lanternring.moon.life.MoonGear.STAR_ORE.defaultBlockState());
		}

		private static void vein(ChunkAccess chunk, BlockPos.MutableBlockPos at, int x0, int z0, int salt, int low, int high, int size, BlockState ore) {
			double x = MoonTerrain.rnd(x0, z0, salt) * 16, z = MoonTerrain.rnd(x0, z0, salt + 200) * 16;
			double y = low + (high - low) * MoonTerrain.rnd(x0, z0, salt + 400);
			for (int n = 0; n < size; n++) {
				int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
				if (bx >= 0 && bx < 16 && bz >= 0 && bz < 16) {
					at.set(x0 + bx, (int) Math.floor(y), z0 + bz);
					BlockState was = chunk.getBlockState(at);
					if (was.is(MoonBlocks.ROCK) || was.is(MoonBlocks.SEA_ROCK)) chunk.setBlockState(at, ore);
				}
				x += MoonTerrain.rnd(x0 + n, z0, salt + 600) * 2 - 1;
				y += MoonTerrain.rnd(x0, z0 + n, salt + 600) * 2 - 1;
				z += MoonTerrain.rnd(x0 + n, z0 + n, salt + 800) * 2 - 1;
			}
		}

		@Override
		public void spawnOriginalMobs(WorldGenRegion region) {
			var chunk = region.getCenter();
			var random = new net.minecraft.world.level.levelgen.WorldgenRandom(new net.minecraft.world.level.levelgen.LegacyRandomSource(region.getSeed()));
			random.setDecorationSeed(region.getSeed(), chunk.getMinBlockX(), chunk.getMinBlockZ());
			net.minecraft.world.level.NaturalSpawner.spawnMobsForChunkGeneration(region, chunk.getWorldPosition().atY(region.getMaxY()), chunk, random);
		}

		@Override
		public int getGenDepth() {
			return HEIGHT;
		}

		@Override
		public int getSeaLevel() {
			return MIN_Y;
		}

		@Override
		public int getMinY() {
			return MIN_Y;
		}

		@Override
		public int getBaseHeight(int x, int z, Heightmap.Types type, LevelHeightAccessor level, RandomState random) {
			MoonTerrain.Column c = MoonTerrain.at(x, z);
			int y = (int) Math.round(c.height);
			while (c.tubeSize > 0 && y > MIN_Y + 2) {
				BlockState s = block(c, x, y, z);
				if (s != null && !s.isAir()) break;
				y--;
			}
			return y + 1;
		}

		@Override
		public NoiseColumn getBaseColumn(int x, int z, LevelHeightAccessor level, RandomState random) {
			MoonTerrain.Column c = MoonTerrain.at(x, z);
			BlockState[] out = new BlockState[HEIGHT];
			for (int i = 0; i < HEIGHT; i++) {
				BlockState s = block(c, x, MIN_Y + i, z);
				out[i] = s == null ? Blocks.AIR.defaultBlockState() : s;
			}
			return new NoiseColumn(MIN_Y, out);
		}

		@Override
		public void addDebugScreenInfo(List<String> lines, RandomState random, BlockPos pos, SamplerContext context) {
			MoonTerrain.Column c = MoonTerrain.at(pos.getX(), pos.getZ());
			lines.add(String.format(java.util.Locale.ROOT, "Moon ground %.1f, sea %.2f, tube %.1f", c.height, c.mare, c.tubeSize));
		}
	}
}
