package com.sparky.lanternring.mob;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.levelgen.Heightmap;

/** MODMOBS: the Builder's creatures as real mobs. First one: the mammoth. */
public final class ModMobs {
	/** 1 to 1 with the Builder model: 4.56 blocks to the shoulder, a trunk and tusks out front. */
	public static final EntityType<Mammoth> MAMMOTH = register("mammoth",
			EntityType.Builder.<Mammoth>of(Mammoth::new, MobCategory.CREATURE).sized(3.4f, 5.6f).eyeHeight(4.8f)
					.noLootTable().clientTrackingRange(12));

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(MAMMOTH, Mammoth.createAttributes());
		// MODPOLISH: every creature of J's from lanternring/beasts.json (T-rex, theropods, croc, megalodon, kraken, Bigfoot, lizard-man, crab, Cthulhu).
		Beasts.init();
		SpawnPlacements.register(MAMMOTH, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Mammoth::checkSpawn);
		// Rare, one or two together, on the plains and the snowy plains.
		BiomeModifications.addSpawn(BiomeSelectors.includeByKey(Biomes.PLAINS, Biomes.SUNFLOWER_PLAINS, Biomes.SNOWY_PLAINS),
				MobCategory.CREATURE, MAMMOTH, 3, 1, 2);
	}

	private ModMobs() {
	}
}
