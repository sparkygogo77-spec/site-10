package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.moon.MoonBlocks;
import com.sparky.lanternring.moon.MoonSettings;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.levelgen.Heightmap;

/** The creatures of the moon: what they are called, how big they are, where they turn up, and their eggs. */
public final class MoonMobs {
	public static final EntityType<DustHopper> HOPPER = register("dust_hopper",
			EntityType.Builder.<DustHopper>of(DustHopper::new, MobCategory.CREATURE).sized(0.6f, 0.95f).eyeHeight(0.72f).clientTrackingRange(8));
	public static final EntityType<Shellback> SHELLBACK = register("shellback",
			EntityType.Builder.<Shellback>of(Shellback::new, MobCategory.CREATURE).sized(1.5f, 1.2f).eyeHeight(0.6f).clientTrackingRange(8));
	public static final EntityType<RilleStalker> STALKER = register("rille_stalker",
			EntityType.Builder.<RilleStalker>of(RilleStalker::new, MobCategory.MONSTER).sized(1.1f, 1.55f).eyeHeight(1.3f).notInPeaceful().clientTrackingRange(8));
	public static final EntityType<MoonSentinel> SENTINEL = register("moon_sentinel",
			EntityType.Builder.<MoonSentinel>of(MoonSentinel::new, MobCategory.MONSTER).sized(1.7f, 3.5f).eyeHeight(3.1f).fireImmune().clientTrackingRange(10));
	public static final EntityType<TubeBorer> BORER = register("tube_borer",
			EntityType.Builder.<TubeBorer>of(TubeBorer::new, MobCategory.MONSTER).sized(3f, 3.1f).eyeHeight(1.6f).fireImmune().notInPeaceful()
					.clientTrackingRange(10).updateInterval(1));
	public static final EntityType<BorerSegment> SEGMENT = register("borer_segment",
			EntityType.Builder.<BorerSegment>of(BorerSegment::new, MobCategory.MISC).sized(2.6f, 2.9f).fireImmune().noLootTable().noSummon().noSave()
					.clientTrackingRange(10).updateInterval(1));

	public static final List<Item> EGGS = new ArrayList<>();

	private MoonMobs() {
	}

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static void egg(String name, EntityType<? extends Mob> type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name + "_spawn_egg"));
		EGGS.add(Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(new Item.Properties().spawnEgg(type).setId(key))));
	}

	static void init() {
		FabricDefaultAttributeRegistry.register(HOPPER, DustHopper.createAttributes());
		FabricDefaultAttributeRegistry.register(SHELLBACK, Shellback.createAttributes());
		FabricDefaultAttributeRegistry.register(STALKER, RilleStalker.createAttributes());
		FabricDefaultAttributeRegistry.register(SENTINEL, MoonSentinel.createAttributes());
		FabricDefaultAttributeRegistry.register(BORER, TubeBorer.createAttributes());
		SpawnPlacements.register(HOPPER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, MoonMobs::grazer);
		SpawnPlacements.register(SHELLBACK, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, MoonMobs::grazer);
		SpawnPlacements.register(STALKER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, MoonMobs::hunter);
		egg("dust_hopper", HOPPER);
		egg("shellback", SHELLBACK);
		egg("rille_stalker", STALKER);
		egg("moon_sentinel", SENTINEL);
		egg("tube_borer", BORER);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> EGGS.forEach(out::accept));
	}

	/** Grazers need the moon's own ground under them, by day or night. */
	private static boolean grazer(EntityType<? extends Mob> type, LevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return MoonSettings.LIFE.on() && MoonBlocks.natural(level.getBlockState(pos.below())) && !landingGround(pos, 0);
	}

	/** Stalkers hunt the surface in any light, less in the day, and leave the landing ground alone. */
	private static boolean hunter(EntityType<? extends Monster> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		if (!MoonSettings.LIFE.on() || landingGround(pos, 24) || !MoonBlocks.natural(level.getBlockState(pos.below()))) return false;
		return Monster.isDarkEnoughToSpawn(level, pos, random) || random.nextInt(5) == 0;
	}

	/** Where people come down nothing hunts. */
	public static boolean landingGround(BlockPos pos, int more) {
		double wide = MoonSettings.GROUND.get() * 8 + more;
		return Math.abs(pos.getX() - MoonSettings.GROUND_X.get()) < wide && Math.abs(pos.getZ() - MoonSettings.GROUND_Z.get()) < wide;
	}

	public static boolean isNight(Level level) {
		return MoonWorld.is(level) && level.isDarkOutside();
	}
}
