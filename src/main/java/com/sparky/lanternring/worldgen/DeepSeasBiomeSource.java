package com.sparky.lanternring.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.sparky.lanternring.LanternRing;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.QuartPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeResolver;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterList;
import net.minecraft.world.level.biome.MultiNoiseBiomeSourceParameterLists;

/**
 * Vanilla's overworld biomes with ours laid into them. Ours are picked by the same climate numbers (temperature,
 * humidity, distance to the coast), so each sits beside the biomes it belongs with, and a little per-column jitter
 * feathers its edge. Biomes are 3D: the open sea is stacked by depth, so fog, light and life change on the way down.
 */
public final class DeepSeasBiomeSource extends BiomeSource {
	public static final ResourceKey<Biome> KELP = key("kelp_cathedral");
	public static final ResourceKey<Biome> TWILIGHT = key("twilight_sea");
	public static final ResourceKey<Biome> ABYSS = key("abyssal_plain");
	public static final ResourceKey<Biome> TRENCH = key("vent_trench");
	public static final ResourceKey<Biome> STEPPE = key("mammoth_steppe");
	public static final ResourceKey<Biome> REDWOOD = key("redwood_giants");
	public static final ResourceKey<Biome> BASALT = key("basalt_coast");
	public static final ResourceKey<Biome> GLOW_MARSH = key("glow_marsh");
	public static final ResourceKey<Biome> SHARDS = key("shard_fields");
	// 🐋 Deep life: the lit shallows, and three bold sea places from J's own words (the glowing one, the wrecks, the magma floor).
	public static final ResourceKey<Biome> REEF = key("sunlit_reef");
	public static final ResourceKey<Biome> GARDEN = key("glowing_garden");
	public static final ResourceKey<Biome> GRAVEYARD = key("ship_graveyard");
	public static final ResourceKey<Biome> EMBER = key("ember_floor");
	private static final java.util.List<ResourceKey<Biome>> OURS =
			java.util.List.of(KELP, TWILIGHT, ABYSS, TRENCH, STEPPE, REDWOOD, BASALT, GLOW_MARSH, SHARDS, REEF, GARDEN, GRAVEYARD, EMBER);
	/** The sea zones where daylight no longer reaches: light, sound, air and sight change here. */
	public static final java.util.List<ResourceKey<Biome>> DEEP = java.util.List.of(TWILIGHT, ABYSS, TRENCH, GARDEN, GRAVEYARD, EMBER);

	/** Below these heights the open water turns into the next zone. */
	public static final int TWILIGHT_TOP = 36, ABYSS_TOP = 4, TRENCH_TOP = -20;

	private static final Set<ResourceKey<Biome>> OPEN_COOL = Set.of(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.SNOWY_PLAINS,
			Biomes.FOREST, Biomes.FLOWER_FOREST, Biomes.TAIGA, Biomes.SNOWY_TAIGA);
	private static final Set<ResourceKey<Biome>> WOODS = Set.of(Biomes.TAIGA, Biomes.FOREST, Biomes.FLOWER_FOREST, Biomes.BIRCH_FOREST,
			Biomes.OLD_GROWTH_BIRCH_FOREST, Biomes.OLD_GROWTH_PINE_TAIGA, Biomes.OLD_GROWTH_SPRUCE_TAIGA, Biomes.DARK_FOREST);
	private static final Set<ResourceKey<Biome>> SHORE = Set.of(Biomes.BEACH, Biomes.STONY_SHORE);
	private static final Set<ResourceKey<Biome>> WARM_LAND = Set.of(Biomes.SAVANNA, Biomes.DESERT, Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS,
			Biomes.FOREST, Biomes.JUNGLE, Biomes.SPARSE_JUNGLE);

	public static final MapCodec<DeepSeasBiomeSource> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
			RegistryOps.<Biome, DeepSeasBiomeSource>retrieveGetter(Registries.BIOME),
			RegistryOps.<MultiNoiseBiomeSourceParameterList, DeepSeasBiomeSource>retrieveElement(MultiNoiseBiomeSourceParameterLists.OVERWORLD)
	).apply(i, DeepSeasBiomeSource::new));

	private final Holder<MultiNoiseBiomeSourceParameterList> vanilla;
	private final Map<ResourceKey<Biome>, Holder<Biome>> ours = new LinkedHashMap<>();

	private DeepSeasBiomeSource(HolderGetter<Biome> biomes, Holder<MultiNoiseBiomeSourceParameterList> vanilla) {
		this.vanilla = vanilla;
		for (ResourceKey<Biome> k : OURS) ours.put(k, biomes.getOrThrow(k));
	}

	private static ResourceKey<Biome> key(String name) {
		return ResourceKey.create(Registries.BIOME, LanternRing.id(name));
	}

	@Override
	protected MapCodec<? extends BiomeSource> codec() {
		return CODEC;
	}

	@Override
	protected Stream<Holder<Biome>> collectPossibleBiomes() {
		return Stream.concat(vanilla.value().parameters().values().stream().map(com.mojang.datafixers.util.Pair::getSecond), ours.values().stream());
	}

	@Override
	public BiomeResolver createResolver(Climate.Sampler sampler) {
		return (x, y, z) -> pick(x, QuartPos.toBlock(y), z, sampler.sample(x, 0, z));
	}

	/** Only depth changes with height, and evenly, so one sample does a whole column. */
	@Override
	public BiomeResolver createResolverForChunk(Climate.Sampler sampler, int x0, int y0, int z0, int sx, int sy, int sz) {
		Map<Long, Climate.TargetPoint> columns = new HashMap<>();
		return (x, y, z) -> pick(x, QuartPos.toBlock(y), z,
				columns.computeIfAbsent((long) x << 32 | z & 0xffffffffL, k -> sampler.sample(x, 0, z)));
	}

	/** The biome at block height y of a column whose climate at y 0 is {@code at0}. */
	private Holder<Biome> pick(int qx, int y, int qz, Climate.TargetPoint at0) {
		float depth0 = Climate.unquantizeCoord(at0.depth());
		float floor = 128 * depth0;
		Holder<Biome> base = vanilla.value().parameters().findValue(new Climate.TargetPoint(at0.temperature(), at0.humidity(),
				at0.continentalness(), at0.erosion(), Climate.quantizeCoord(depth0 - y / 128f), at0.weirdness()));
		if (y < floor - 16) return base;   // underground: caves stay as they are
		ResourceKey<Biome> ours = ours(qx, y, qz, at0, floor, base);
		return ours == null ? base : this.ours.get(ours);
	}

	private static ResourceKey<Biome> ours(int qx, int y, int qz, Climate.TargetPoint p, float floor, Holder<Biome> base) {
		float j = jitter(qx, qz);
		float t = Climate.unquantizeCoord(p.temperature()) + j;
		float h = Climate.unquantizeCoord(p.humidity()) - j;
		float c = Climate.unquantizeCoord(p.continentalness());
		float w = Climate.unquantizeCoord(p.weirdness());
		if (c < -0.19f) {
			if (base.is(Biomes.MUSHROOM_FIELDS)) return null;
			if (floor >= 60) return c < -0.34f ? BASALT : null;   // a seamount that broke the surface
			if (floor > 16 && c > -0.46f && c < -0.25f + j && t > -0.45f && t < 0.5f && h > -0.12f) return KELP;
			if (y < TRENCH_TOP && floor < -27) return t + w * 0.4f > 0.12f ? EMBER : TRENCH;
			if (y < ABYSS_TOP && floor < 0) return h + w * 0.5f > 0.16f ? GRAVEYARD : ABYSS;
			if (y < TWILIGHT_TOP && floor < 30) return floor > -2 && t - h * 0.5f > 0.0f ? GARDEN : TWILIGHT;
			if (floor >= 30 && c > -0.4f && t > -0.2f && t < 0.5f) return REEF;
			return null;
		}
		ResourceKey<Biome> b = base.unwrapKey().orElse(null);
		if (b == null) return null;
		if (t > 0.1f && h < 0.05f && (SHORE.contains(b) || c < 0.01f && WARM_LAND.contains(b))) return BASALT;
		if (b == Biomes.SWAMP ? h > -0.1f : b == Biomes.MANGROVE_SWAMP && w > 0) return GLOW_MARSH;
		if (t > -0.5f && t < -0.17f && h < -0.02f && OPEN_COOL.contains(b)) return STEPPE;
		if (t > -0.22f && t < 0.06f && h > 0.08f && WOODS.contains(b)) return REDWOOD;
		if (t > 0.2f && t < 0.5f && h < -0.12f && c > 0.05f && w > 0.04f && WARM_LAND.contains(b)) return SHARDS;
		return null;
	}

	/** Two grains of per-column noise, about +-0.03: edges interlock in patches instead of following a clean line. */
	private static float jitter(int x, int z) {
		return 0.018f * hash(x, z) + 0.022f * hash(Math.floorDiv(x, 3) + 9001, Math.floorDiv(z, 3));
	}

	private static float hash(int x, int z) {
		long n = x * 341873128712L + z * 132897987541L;
		n = (n ^ n >>> 29) * 0x9E3779B97F4A7C15L;
		return ((n >>> 40) / (float) (1 << 23)) - 1f;
	}
}
