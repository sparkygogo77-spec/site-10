package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.WhatsNew;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.moon.MoonWorld;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.ToolMaterial;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.equipment.ArmorMaterial;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

/**
 * What only the moon has and what it is good for. Moonstone (blue, in the rock and on shellbacks' backs) and star metal (in
 * fallen stars, in the middle of the craters with bright rays) make three things that go into the ring for good, a suit for
 * long jumps, a pick, a chart of the places nobody has found yet, and the blocks of a base that uses the light gravity.
 */
public final class MoonGear {
	public static final List<Item> ITEMS = new ArrayList<>();

	/** The ring's moon upgrades: one bit each. */
	public static final DataComponentType<Integer> UPGRADES = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, LanternRing.id("moon_upgrades"),
			DataComponentType.<Integer>builder().persistent(ExtraCodecs.NON_NEGATIVE_INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
	public static final int DRIVE = 1, CELL = 2, HEART = 4;

	// ---- in the ground ----
	public static final Block MOONSTONE_ORE = block("moonstone_ore", Block::new, rock(MapColor.STONE, 3f, SoundType.STONE).lightLevel(s -> 3));
	public static final Block STAR_ORE = block("star_metal_ore", Block::new, rock(MapColor.COLOR_BLACK, 6f, SoundType.NETHERITE_BLOCK).lightLevel(s -> 4));

	// ---- to build with ----
	public static final Block MOONSTONE_BLOCK = block("moonstone_block", Block::new, rock(MapColor.COLOR_LIGHT_BLUE, 2f, SoundType.AMETHYST).lightLevel(s -> 9));
	public static final Block STAR_BLOCK = block("star_metal_block", Block::new, rock(MapColor.COLOR_GRAY, 6f, SoundType.NETHERITE_BLOCK));
	public static final Block TILES = block("moon_tiles", Block::new, rock(MapColor.STONE, 1.5f, SoundType.STONE));
	public static final Block GLASS = block("moon_glass", p -> new TransparentBlock(p) {
	}, BlockBehaviour.Properties.of().mapColor(MapColor.NONE).strength(0.6f, 8f).sound(SoundType.GLASS).noOcclusion().isValidSpawn((s, l, p, e) -> false)
			.isRedstoneConductor((s, l, p) -> false).isSuffocating((s, l, p) -> false));
	public static final Block LAMP = block("moon_lamp", Block::new, rock(MapColor.COLOR_LIGHT_BLUE, 0.8f, SoundType.GLASS).lightLevel(s -> 15));
	public static final Block BRICK_STAIRS = block("moon_brick_stairs", p -> new StairBlock(com.sparky.lanternring.moon.MoonBlocks.BRICKS.defaultBlockState(), p) {
	}, rock(MapColor.STONE, 1.5f, SoundType.STONE));
	public static final Block BRICK_SLAB = block("moon_brick_slab", SlabBlock::new, rock(MapColor.STONE, 1.5f, SoundType.STONE));
	public static final Block BRICK_WALL = block("moon_brick_wall", WallBlock::new, rock(MapColor.STONE, 1.5f, SoundType.STONE).forceSolidOn());
	public static final Block TILE_SLAB = block("moon_tile_slab", SlabBlock::new, rock(MapColor.STONE, 1.5f, SoundType.STONE));
	public static final Block PAD = block("landing_pad", Block::new, rock(MapColor.COLOR_GRAY, 2f, SoundType.COPPER).lightLevel(s -> 5));
	public static final Block PAD_LIGHT = block("pad_light", MoonFixtures.Low::new, metal(SoundType.COPPER).lightLevel(s -> 12));
	public static final Block LAUNCH_PAD = block("launch_pad", MoonFixtures.Launch::new, rock(MapColor.EMERALD, 2f, SoundType.COPPER).lightLevel(s -> 6));
	public static final Block GIRDER = block("star_girder", MoonFixtures.Girder::new, metal(SoundType.COPPER_GRATE));
	public static final Block LIGHT_DOOR = block("light_door", MoonFixtures.LightDoor::new, BlockBehaviour.Properties.of().mapColor(MapColor.EMERALD)
			.strength(1f, 1200f).sound(SoundType.AMETHYST).noOcclusion().lightLevel(s -> 8).isSuffocating((s, l, p) -> false));
	public static final Block CREW_FLAG = block("crew_flag", MoonFixtures.CrewFlag::new, metal(SoundType.METAL).noCollision().lightLevel(s -> 4));

	// ---- to hold ----
	public static final Item MOONSTONE = item("moonstone", Item::new, new Item.Properties());
	public static final Item RAW_STAR = item("raw_star_metal", Item::new, new Item.Properties().fireResistant());
	public static final Item STAR_INGOT = item("star_metal_ingot", Item::new, new Item.Properties().fireResistant());
	public static final Item BORER_HEART = item("borer_heart", p -> new Told(p, "Still warm, and still humming.", "The last part of a Star Drive"), new Item.Properties().rarity(Rarity.EPIC));
	public static final Item STAR_DRIVE = item("star_drive", p -> new Upgrade(p, DRIVE, "Star Drive", "the trip to the moon and home takes half the time"),
			new Item.Properties().stacksTo(1).rarity(Rarity.EPIC));
	public static final Item HELIUM_CELL = item("helium_cell", p -> new Upgrade(p, CELL, "Helium Cell", "everything the ring does costs a third less"),
			new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
	public static final Item MOONSTONE_HEART = item("moonstone_heart", p -> new Upgrade(p, HEART, "Moonstone Heart", "the ring fills by itself on the moon, and under the night sky on earth"),
			new Item.Properties().stacksTo(1).rarity(Rarity.RARE));
	public static final Item STAR_CHART = item("star_chart", StarChart::new, new Item.Properties().stacksTo(1));

	private static final TagKey<Item> REPAIRS = TagKey.create(Registries.ITEM, LanternRing.id("repairs_moon_suit"));
	private static final ArmorMaterial SUIT = new ArmorMaterial(30, Map.of(ArmorType.HELMET, 3, ArmorType.CHESTPLATE, 7, ArmorType.LEGGINGS, 6, ArmorType.BOOTS, 3, ArmorType.BODY, 8),
			14, SoundEvents.ARMOR_EQUIP_IRON, 1.5f, 0, REPAIRS, ResourceKey.create(EquipmentAssets.ROOT_ID, LanternRing.id("moon_suit")));
	public static final Item HELMET = item("moon_suit_helmet", p -> new Told(p, "Finds ore: hold a pick, and sparks point to the nearest"), suit(ArmorType.HELMET));
	public static final Item CHEST = item("moon_suit_chestplate", p -> new Told(p, "Boost pack: jump again in the air"), suit(ArmorType.CHESTPLATE));
	public static final Item LEGS = item("moon_suit_leggings", p -> new Told(p, "Long strides: faster, and up whole blocks"), suit(ArmorType.LEGGINGS));
	public static final Item BOOTS = item("moon_suit_boots", p -> new Told(p, "Soft landings from any height, anywhere"), suit(ArmorType.BOOTS));
	private static final ToolMaterial STAR = new ToolMaterial(BlockTags.INCORRECT_FOR_DIAMOND_TOOL, 1900, 10, 3.5f, 16, REPAIRS);
	public static final Item PICK = item("star_metal_pickaxe", Item::new, new Item.Properties().pickaxe(STAR, 1, -2.8f));

	private MoonGear() {
	}

	static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(out -> ITEMS.forEach(out::accept));
	}

	private static Item.Properties suit(ArmorType type) {
		EquipmentSlotGroup on = EquipmentSlotGroup.bySlot(type.getSlot());
		ItemAttributeModifiers a = SUIT.createAttributes(type);
		if (type == ArmorType.LEGGINGS) {
			a = with(a, Attributes.MOVEMENT_SPEED, "stride", 0.18, AttributeModifier.Operation.ADD_MULTIPLIED_BASE, on);
			a = with(a, Attributes.STEP_HEIGHT, "step", 0.5, AttributeModifier.Operation.ADD_VALUE, on);
		}
		if (type == ArmorType.BOOTS) a = with(a, Attributes.FALL_DAMAGE_MULTIPLIER, "landing", -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL, on);
		return new Item.Properties().humanoidArmor(SUIT, type).attributes(a).rarity(Rarity.UNCOMMON);
	}

	private static ItemAttributeModifiers with(ItemAttributeModifiers a, net.minecraft.core.Holder<Attribute> what, String name, double much, AttributeModifier.Operation how,
			EquipmentSlotGroup on) {
		return a.withModifierAdded(what, new AttributeModifier(LanternRing.id("moon_suit." + name), much, how), on);
	}

	static boolean wears(LivingEntity who, EquipmentSlot slot, Item what) {
		return who.getItemBySlot(slot).is(what);
	}

	private static BlockBehaviour.Properties rock(MapColor color, float strength, SoundType sound) {
		return BlockBehaviour.Properties.of().mapColor(color).strength(strength, strength * 4).sound(sound).requiresCorrectToolForDrops();
	}

	private static BlockBehaviour.Properties metal(SoundType sound) {
		return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(1.2f, 8f).sound(sound).noOcclusion();
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, LanternRing.id(name));
		Block b = Registry.register(BuiltInRegistries.BLOCK, key, factory.apply(props.setId(key)));
		item(name, p -> new BlockItem(b, p), new Item.Properties().useBlockDescriptionPrefix());
		return b;
	}

	private static Item item(String name, Function<Item.Properties, Item> factory, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, LanternRing.id(name));
		Item i = Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
		ITEMS.add(i);
		return i;
	}

	// ---- the ring ----

	public static boolean has(ItemStack ring, int upgrade) {
		return (ring.getOrDefault(UPGRADES, 0) & upgrade) != 0;
	}

	/** What the ring really pays for {@code cost}: a third less with a Helium Cell. Small costs are saved now and then instead. */
	public static int pays(ItemStack ring, int cost) {
		return cost > 0 && has(ring, CELL) ? (cost * 2 + (int) (Math.random() * 3)) / 3 : cost;
	}

	/** Ticks of a trip for whoever leads it. */
	public static int tripTicks(ServerPlayer p, int usual) {
		ItemStack ring = RingFlight.findRing(p);
		return !ring.isEmpty() && has(ring, DRIVE) ? Math.max(400, usual / 2) : usual;
	}

	public static void tooltip(ItemStack ring, Consumer<Component> out) {
		if (has(ring, DRIVE)) out.accept(Component.literal("Star Drive: moon in half the time").withStyle(ChatFormatting.AQUA));
		if (has(ring, CELL)) out.accept(Component.literal("Helium Cell: costs a third less").withStyle(ChatFormatting.AQUA));
		if (has(ring, HEART)) out.accept(Component.literal("Moonstone Heart: fills in moonlight").withStyle(ChatFormatting.AQUA));
	}

	/** Every ten ticks: the suit and the ring do their quiet work. */
	static void tick(ServerPlayer p) {
		ItemStack ring = RingFlight.findRing(p);
		if (!ring.isEmpty() && has(ring, HEART) && PowerRingItem.getCharge(ring) < PowerRingItem.MAX_CHARGE) {
			ServerLevel level = p.level();
			boolean moon = MoonWorld.is(level);
			if (moon || level.dimension() == Level.OVERWORLD && level.isDarkOutside() && level.canSeeSky(p.blockPosition().above())) {
				PowerRingItem.setCharge(ring, PowerRingItem.getCharge(ring) + (moon ? 3 : 1));
			}
		}
		if (p.tickCount % 40 < 10 && wears(p, EquipmentSlot.HEAD, HELMET) && p.getMainHandItem().is(net.minecraft.tags.ItemTags.PICKAXES)) OreSense.point(p);
	}

	/** An item with a line or two about itself. */
	private static class Told extends Item {
		private final String[] lines;

		Told(Properties p, String... lines) {
			super(p);
			this.lines = lines;
		}

		@Override
		public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> out, TooltipFlag flag) {
			for (String l : lines) out.accept(Component.literal(l).withStyle(ChatFormatting.GRAY));
		}
	}

	/** Use it and it goes into your ring, for good. */
	private static final class Upgrade extends Told {
		private final int bit;
		private final String name, does;

		Upgrade(Properties p, int bit, String name, String does) {
			super(p, Character.toUpperCase(does.charAt(0)) + does.substring(1), "Use it: it goes into your ring for good");
			this.bit = bit;
			this.name = name;
			this.does = does;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
			ItemStack ring = RingFlight.findRing(p);
			if (ring.isEmpty() || has(ring, bit)) {
				p.sendOverlayMessage(Component.literal(ring.isEmpty() ? "You need a ring for that" : "Your ring has a " + name + " already"));
				return InteractionResult.FAIL;
			}
			ring.set(UPGRADES, ring.getOrDefault(UPGRADES, 0) | bit);
			p.getItemInHand(hand).consume(1, p);
			p.sendOverlayMessage(Component.literal(name + ": " + does).withStyle(ChatFormatting.AQUA));
			ServerLevel at = p.level();
			at.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getY() + 1.1, p.getZ(), 40, 0.5, 0.7, 0.5, 0.05);
			at.sendParticles(ParticleTypes.GLOW, p.getX(), p.getY() + 1.1, p.getZ(), 30, 0.6, 0.8, 0.6, 0);
			at.playSound(null, p.blockPosition(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1f, 1.2f);
			at.playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2f, 0.8f);
			WhatsNew.done(p, "moon.upgrade");
			return InteractionResult.SUCCESS;
		}
	}
}
