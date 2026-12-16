package com.sparky.lanternring.gunplay;

import com.sparky.lanternring.LanternRing;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * 🎯 GUNPLAY: what this lane adds to the game: the grenades (frag, smoke, flash, sticky), the chalk wall gun, and the special
 * guns' server side. The M16 and the special guns themselves are guns.json guns (zombies/Guns).
 */
public final class Gunplay {
	public static final EntityType<Grenade> GRENADE = entity("grenade",
			EntityType.Builder.<Grenade>of(Grenade::new, MobCategory.MISC).sized(0.25f, 0.25f).noLootTable().clientTrackingRange(8).updateInterval(1));

	public static final Item FRAG = item("frag_grenade", p -> new GrenadeItem(Grenade.FRAG, p), new Item.Properties().stacksTo(8));
	public static final Item SMOKE = item("smoke_grenade", p -> new GrenadeItem(Grenade.SMOKE, p), new Item.Properties().stacksTo(8));
	public static final Item FLASH = item("flash_grenade", p -> new GrenadeItem(Grenade.FLASH, p), new Item.Properties().stacksTo(8));
	public static final Item STICKY = item("sticky_bomb", p -> new GrenadeItem(Grenade.STICKY, p), new Item.Properties().stacksTo(8));

	public static final Block CHALK = block("wall_chalk", WallChalk.ChalkBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.SNOW).strength(0.3f).sound(SoundType.CALCITE).noCollision().noOcclusion().lightLevel(s -> 3));
	public static final Item CHALK_ITEM = item("wall_chalk", p -> new BlockItem(CHALK, p.useBlockDescriptionPrefix()), new Item.Properties());
	public static final BlockEntityType<WallChalk.Chalk> CHALK_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, LanternRing.id("wall_chalk"),
			new BlockEntityType<>(WallChalk.Chalk::new, java.util.Set.of(CHALK)));

	private Gunplay() {
	}

	private static <T extends net.minecraft.world.entity.Entity> EntityType<T> entity(String name, EntityType.Builder<T> builder) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
	}

	private static Block block(String name, java.util.function.Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item item(String name, java.util.function.Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	public static void init() {
		GunplayNet.register();
		SpecialGuns.register();
		ServerTickEvents.END_SERVER_TICK.register(Grenade.Clouds::tick);
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(out -> {
			out.accept(FRAG);
			out.accept(SMOKE);
			out.accept(FLASH);
			out.accept(STICKY);
			out.accept(CHALK_ITEM);
		});
	}
}
