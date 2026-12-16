package com.sparky.lanternring.drinks;

import com.sparky.lanternring.LanternRing;
import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 🥤 TOOLKIT drinks and vending (J, 16 Dec: "give me vending machines that dispense drinks like potions"): six drinks in
 * their own bottles, each leaving its empty bottle; a coin; and the vending machine that sells them. One entry point.
 */
public final class Drinks {
	private static final Map<Drink, Item> EMPTY = new EnumMap<>(Drink.class);
	private static final Map<Drink, Item> FULL = new EnumMap<>(Drink.class);

	static {
		DrinkSounds.register();
		for (Drink d : Drink.values()) {
			Item empty = item("empty_" + d.id, Item::new, new Item.Properties().stacksTo(16));
			EMPTY.put(d, empty);
			Consumable drinking = Consumable.builder()
					.consumeSeconds(1.6f)
					.animation(ItemUseAnimation.DRINK)
					.sound(DrinkSounds.GULP)
					.hasConsumeParticles(false)
					.onConsume(new ApplyStatusEffectsConsumeEffect(d.instances()))
					.build();
			FULL.put(d, item(d.id, p -> new DrinkItem(d, p), new Item.Properties().stacksTo(16).component(DataComponents.CONSUMABLE, drinking).usingConvertsTo(empty)));
		}
	}

	/** Pays for one drink at a vending machine (an emerald does too). */
	public static final Item COIN = item("coin", Item::new, new Item.Properties().stacksTo(64));

	public static final Block VENDING_MACHINE = block("vending_machine", VendingMachineBlock::new, BlockBehaviour.Properties.of()
			.mapColor(MapColor.COLOR_BLUE).strength(3.5f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion()
			.lightLevel(s -> 9).pushReaction(PushReaction.IMMOVEABLE));
	public static final BlockEntityType<VendingMachineBlockEntity> VENDING_ENTITY = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
			LanternRing.id("vending_machine"), new BlockEntityType<>(VendingMachineBlockEntity::new, Set.of(VENDING_MACHINE)));
	public static final Item VENDING_MACHINE_ITEM = item("vending_machine", p -> new BlockItem(VENDING_MACHINE, p), new Item.Properties().useBlockDescriptionPrefix());

	private Drinks() {
	}

	public static Item drink(Drink d) {
		return FULL.get(d);
	}

	public static Item empty(Drink d) {
		return EMPTY.get(d);
	}

	public static ItemStack stack(Drink d) {
		return new ItemStack(FULL.get(d));
	}

	/** Which drink this empty bottle held, or null. */
	public static Drink emptyOf(ItemStack s) {
		for (Map.Entry<Drink, Item> e : EMPTY.entrySet()) if (s.is(e.getValue())) return e.getKey();
		return null;
	}

	/** What pays at a vending machine. */
	public static boolean pays(ItemStack s) {
		return s.is(COIN) || s.is(Items.EMERALD);
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
	}

	public static void register() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS).register(out -> {
			for (Drink d : Drink.values()) out.accept(FULL.get(d));
			for (Drink d : Drink.values()) out.accept(EMPTY.get(d));
			out.accept(COIN);
			out.accept(VENDING_MACHINE_ITEM);
		});
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(out -> out.accept(VENDING_MACHINE_ITEM));
	}
}
