package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.LanternRing;
import java.util.function.Function;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;

/**
 * 🪚 TOOLKIT (J, 16 Dec 2026: "give me a chainsaw, give me proper axe physics"): the chainsaw and its fuel can, axes that chop,
 * stick and fly, and trees that fall. One entry point: {@link #register()} from LanternRing.
 */
public final class Toolkit {
	public static final DataComponentType<Integer> SAW_FUEL = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LanternRing.id("saw_fuel"),
			DataComponentType.<Integer>builder().persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
	public static final DataComponentType<Integer> SAW_STATE = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LanternRing.id("saw_state"),
			DataComponentType.<Integer>builder().persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());

	public static final EntityType<FallingTree> FALLING_TREE = entity("falling_tree",
			EntityType.Builder.<FallingTree>of(FallingTree::new, MobCategory.MISC).sized(0.5f, 0.5f).noLootTable().noSummon().fireImmune()
					.clientTrackingRange(12).updateInterval(20));
	public static final EntityType<ThrownAxe> THROWN_AXE = entity("thrown_axe",
			EntityType.Builder.<ThrownAxe>of(ThrownAxe::new, MobCategory.MISC).sized(0.5f, 0.5f).noLootTable().clientTrackingRange(6).updateInterval(1));

	public static final Item CHAINSAW = item("chainsaw", ChainsawItem::new,
			new Item.Properties().stacksTo(1).durability(900).rarity(Rarity.UNCOMMON).component(SAW_FUEL, ChainsawItem.TANK / 2).component(SAW_STATE, 0));
	public static final Item FUEL_CAN = item("fuel_can", FuelCanItem::new, new Item.Properties().stacksTo(1).durability(4));

	private Toolkit() {
	}

	private static <T extends Entity> EntityType<T> entity(String name, EntityType.Builder<T> b) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ENTITY_TYPE, key, b.build(key));
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	public static void register() {
		ToolSounds.register();
		ToolFx.register();
		AxeChops.register();
		ChainsawCut.register();
		ServerLifecycleEvents.SERVER_STARTING.register(s -> ChainsawItem.clearPulls());
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(out -> {
			out.accept(CHAINSAW);
			out.accept(FUEL_CAN);
		});
	}
}
