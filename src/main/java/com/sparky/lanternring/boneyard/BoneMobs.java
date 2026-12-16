package com.sparky.lanternring.boneyard;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * BONEYARD: what lives in the giant dead skeletons. Bone pickers strip the bones in packs, ossuary lurkers lie among them
 * looking like more bones, and a marrow hoarder sleeps on the treasure in the skull.
 */
public final class BoneMobs {
	public static final EntityType<BonePicker> PICKER = register("bone_picker",
			EntityType.Builder.<BonePicker>of(BonePicker::new, MobCategory.MONSTER).sized(0.95f, 1.15f).eyeHeight(1.1f).clientTrackingRange(10));
	public static final EntityType<OssuaryLurker> LURKER = register("ossuary_lurker",
			EntityType.Builder.<OssuaryLurker>of(OssuaryLurker::new, MobCategory.MONSTER).sized(1.3f, 0.6f).eyeHeight(0.35f).notInPeaceful().clientTrackingRange(10));
	public static final EntityType<MarrowHoarder> HOARDER = register("marrow_hoarder",
			EntityType.Builder.<MarrowHoarder>of(MarrowHoarder::new, MobCategory.MONSTER).sized(2.4f, 2.2f).eyeHeight(1.55f).notInPeaceful().clientTrackingRange(12));

	public static final List<Item> EGGS = new ArrayList<>();

	private BoneMobs() {
	}

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static void egg(String name, EntityType<? extends Mob> type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name + "_spawn_egg"));
		EGGS.add(Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(new Item.Properties().spawnEgg(type).setId(key))));
	}

	public static void init() {
		FabricDefaultAttributeRegistry.register(PICKER, BonePicker.createAttributes());
		FabricDefaultAttributeRegistry.register(LURKER, OssuaryLurker.createAttributes());
		FabricDefaultAttributeRegistry.register(HOARDER, MarrowHoarder.createAttributes());
		SpawnPlacements.register(PICKER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkAnyLightMonsterSpawnRules);
		SpawnPlacements.register(LURKER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules);
		SpawnPlacements.register(HOARDER, SpawnPlacementTypes.ON_GROUND, Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, Monster::checkMonsterSpawnRules);
		egg("bone_picker", PICKER);
		egg("ossuary_lurker", LURKER);
		egg("marrow_hoarder", HOARDER);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> EGGS.forEach(out::accept));
		// Breaking blocks and opening chests near a sleeping hoarder is loud.
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
			if (level instanceof ServerLevel server) MarrowHoarder.noise(server, pos, 25);
		});
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (level instanceof ServerLevel server && level.getBlockEntity(hit.getBlockPos()) instanceof Container)
				MarrowHoarder.noise(server, hit.getBlockPos(), 25);
			return InteractionResult.PASS;
		});
	}
}
