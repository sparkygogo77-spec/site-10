package com.sparky.lanternring.mob;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.ally.ModEntities;
import com.sparky.lanternring.corps.CorpsMobs;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;

/**
 * MODMOBS2: a spawn egg for every Lantern Ring mob that has none yet, in the creative Spawn Eggs tab.
 * (The corps villager, corps golem, sky raider and diving hawk eggs live with their mobs.) The texture of
 * each egg is {@code textures/item/<id>_spawn_egg.png}, made by tools/gen_mob_eggs.py in the mob's colours.
 */
public final class MobEggs {
	/** Every egg this class made, in tab order. */
	public static final List<Item> EGGS = new ArrayList<>();
	/** The entity-type ids of those eggs (and of the older eggs elsewhere), for the tests. */
	public static final List<EntityType<? extends Mob>> TYPES = new ArrayList<>();

	private static Item egg(String id, EntityType<? extends Mob> type) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(id + "_spawn_egg"));
		Item item = Registry.register(BuiltInRegistries.ITEM, key, new SpawnEggItem(new Item.Properties().spawnEgg(type).setId(key)));
		EGGS.add(item);
		TYPES.add(type);
		return item;
	}

	/** Called once from the mod's initialiser, after every entity type is registered. */
	public static void init() {
		egg("mammoth", ModMobs.MAMMOTH);
		egg("warden_construct", ModEntities.WARDEN);
		egg("dragon_construct", ModEntities.DRAGON);
		egg("sentry_construct", ModEntities.SENTRY);
		egg("pig_construct", ModEntities.PIG);
		egg("brood_spider", ModEntities.BROOD_SPIDER);
		egg("spiderling", ModEntities.SPIDERLING);
		egg("rage_bull", ModEntities.RAGE_BULL);
		egg("dread_runner", ModEntities.DREAD_RUNNER);
		egg("rage_warden", CorpsMobs.RAGE_WARDEN);
		egg("rage_cat", CorpsMobs.RAGE_CAT);
		egg("blue_ravager", CorpsMobs.BLUE_RAVAGER);
		egg("carriage_horse", com.sparky.lanternring.carriage.Carriages.HORSE);
		for (var e : Beasts.TYPES.entrySet()) egg(e.getKey(), e.getValue());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> {
			for (Item item : EGGS) output.accept(item);
		});
	}

	private MobEggs() {
	}
}
