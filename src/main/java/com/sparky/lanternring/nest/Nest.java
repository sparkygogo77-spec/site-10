package com.sparky.lanternring.nest;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;

/**
 * 🕷 SPIDERNEST (J 16 Dec: "scary mobs and complex bosses that require you and whoever youre playing with (multiplayer
 * compatibility is a must"): the Brood Queen's nest. Under villages and in jungles a shaft drops into a webbed tunnel, past
 * cocooned villagers to rescue, into the Queen's hall with an egg chamber on each side.
 * <ul>
 * <li>{@link BroodQueen}: J's albino orb-weaver as a queen; webs, spiderling waves, acid and a drop from the roof, each with
 * its tell; her health grows with every player in the fight.</li>
 * <li>{@link WebWrap}: the Queen's web round a player; alone it takes long to struggle out, a friend cuts you free.</li>
 * <li>{@link EggSac}: both chambers must burn within a few seconds of each other, or the other chamber hatches.</li>
 * <li>{@link SilkCocoon}: a villager wrapped in silk; cut it open and they walk free.</li>
 * <li>{@link NestDread}: skittering over your head, spiders dropping from the roof, the dark, webs closing behind.</li>
 * <li>{@link Venom}: the Queen drops silk and venom; venom coats a blade (poison and extra damage per hit).</li>
 * </ul>
 * Every number is in {@link NestSettings}. The server holds every state; entities sync it to every client.
 */
public final class Nest {
	public static final EntityType<BroodQueen> QUEEN = register("brood_queen",
			EntityType.Builder.<BroodQueen>of(BroodQueen::new, MobCategory.MONSTER).sized(1.9f, 2.6f).eyeHeight(1.5f).notInPeaceful().clientTrackingRange(12));
	public static final EntityType<EggSac> SAC = register("egg_sac",
			EntityType.Builder.<EggSac>of(EggSac::new, MobCategory.MISC).sized(0.85f, 1.2f).eyeHeight(0.6f).clientTrackingRange(8));
	public static final EntityType<SilkCocoon> COCOON = register("silk_cocoon",
			EntityType.Builder.<SilkCocoon>of(SilkCocoon::new, MobCategory.MISC).sized(0.7f, 1.9f).eyeHeight(1.6f).clientTrackingRange(8));
	public static final EntityType<WebWrap> WRAP = register("web_wrap",
			EntityType.Builder.<WebWrap>of(WebWrap::new, MobCategory.MISC).sized(0.9f, 2.0f).eyeHeight(1.6f).clientTrackingRange(10));
	public static final EntityType<NestSpit> SPIT = register("nest_spit",
			EntityType.Builder.<NestSpit>of(NestSpit::new, MobCategory.MISC).sized(0.45f, 0.45f).clientTrackingRange(8).updateInterval(2));

	public static final StructureType<NestStructure> STRUCTURE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, LanternRing.id("spider_nest"),
			() -> NestStructure.CODEC);
	public static final StructurePieceType PIECE = Registry.register(BuiltInRegistries.STRUCTURE_PIECE, LanternRing.id("spider_nest"),
			(StructurePieceType.ContextlessType) NestPiece::new);
	public static final ResourceKey<Structure> VILLAGE_NEST = ResourceKey.create(Registries.STRUCTURE, LanternRing.id("spider_nest_village"));
	public static final ResourceKey<Structure> JUNGLE_NEST = ResourceKey.create(Registries.STRUCTURE, LanternRing.id("spider_nest_jungle"));

	public static final Item SILK = item("brood_silk", new Item(props("brood_silk")));
	public static final Item VENOM = item("queen_venom", new Venom(props("queen_venom").stacksTo(16)));
	public static final List<Item> ITEMS = new ArrayList<>();

	private Nest() {
	}

	private static Item.Properties props(String name) {
		return new Item.Properties().setId(ResourceKey.create(Registries.ITEM, LanternRing.id(name)));
	}

	private static Item item(String name, Item item) {
		return Registry.register(BuiltInRegistries.ITEM, ResourceKey.create(Registries.ITEM, LanternRing.id(name)), item);
	}

	private static <T extends Entity> EntityType<T> register(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	public static void init() {
		NestSettings.load();
		FabricDefaultAttributeRegistry.register(QUEEN, BroodQueen.createAttributes());
		FabricDefaultAttributeRegistry.register(SAC, EggSac.createAttributes());
		FabricDefaultAttributeRegistry.register(COCOON, SilkCocoon.createAttributes());
		FabricDefaultAttributeRegistry.register(WRAP, WebWrap.createAttributes());
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, LanternRing.id("brood_queen_spawn_egg"));
		Item eggItem = Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().spawnEgg(QUEEN).setId(egg)));
		ITEMS.add(SILK);
		ITEMS.add(VENOM);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(out -> out.accept(eggItem));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(out -> ITEMS.forEach(out::accept));
		WebWrap.init();
		Venom.init();
		NestCommand.register();
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (var level : server.getAllLevels()) {
				NestFights.tick(level);
				NestDread.tick(level);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> NestFights.clear());
	}
}
