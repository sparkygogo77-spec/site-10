package com.sparky.lanternring.moon;

import com.sparky.lanternring.LanternRing;
import com.sparky.lanternring.RingFlight;
import com.sparky.lanternring.item.PowerRingItem;
import com.sparky.lanternring.moon.life.MoonGear;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What the moon is made of, what is in it, and the flag and tracks of the landing ground. */
public final class MoonBlocks {
	public static final List<Item> ITEMS = new ArrayList<>();

	public static final Block DUST = block("moon_dust", Block::new, stone(MapColor.COLOR_LIGHT_GRAY, 0.5f, SoundType.SAND, false));
	public static final Block ROCK = block("moon_rock", Block::new, stone(MapColor.STONE, 1.5f, SoundType.STONE, true));
	public static final Block SEA_ROCK = block("moon_sea_rock", Block::new, stone(MapColor.COLOR_GRAY, 1.7f, SoundType.BASALT, true));
	public static final Block BRICKS = block("moon_bricks", Block::new, stone(MapColor.STONE, 1.5f, SoundType.STONE, true));
	public static final Block IRON_ORE = block("meteor_iron_ore", Block::new, stone(MapColor.STONE, 3f, SoundType.STONE, true));
	public static final Block HELIUM_ORE = block("helium_crystal_ore", Block::new,
			stone(MapColor.STONE, 3f, SoundType.STONE, true).lightLevel(s -> 7));
	public static final Block ICE = block("moon_ice", Block::new, stone(MapColor.ICE, 0.8f, SoundType.GLASS, false).friction(0.98f));
	public static final Block FLAG = block("moon_flag", p -> new Standing(p, Block.box(5, 0, 5, 11, 16, 11)),
			BlockBehaviour.Properties.of().mapColor(MapColor.EMERALD).strength(0.3f).sound(SoundType.METAL).noCollision().noOcclusion()
					.lightLevel(s -> 6).pushReaction(PushReaction.POPPED));
	public static final Block TRACK = block("moon_track", p -> new Standing(p, Block.box(1, 0, 1, 15, 1, 15)),
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_LIGHT_GRAY).noCollision().noOcclusion().instabreak().sound(SoundType.SAND)
					.replaceable().pushReaction(PushReaction.POPPED));

	public static final Item HELIUM = item("helium_crystal", Helium::new, new Item.Properties());

	private MoonBlocks() {
	}

	/** The moon's own ground, as it was before anybody came. */
	public static boolean natural(BlockState s) {
		return s.is(DUST) || s.is(ROCK) || s.is(SEA_ROCK) || s.is(IRON_ORE) || s.is(HELIUM_ORE) || s.is(ICE) || s.is(TRACK) || s.is(MoonGear.MOONSTONE_ORE)
				|| s.is(MoonGear.STAR_ORE);
	}

	static void init() {
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.NATURAL_BLOCKS).register(out -> ITEMS.forEach(out::accept));
	}

	private static BlockBehaviour.Properties stone(MapColor color, float strength, SoundType sound, boolean tool) {
		BlockBehaviour.Properties p = BlockBehaviour.Properties.of().mapColor(color).strength(strength, strength * 4).sound(sound);
		return tool ? p.requiresCorrectToolForDrops() : p;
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

	/** Something thin that needs solid ground under it. */
	private static final class Standing extends Block {
		private final VoxelShape shape;

		Standing(Properties p, VoxelShape shape) {
			super(p);
			this.shape = shape;
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return shape;
		}

		@Override
		protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
			return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
				BlockPos other, BlockState otherState, RandomSource r) {
			return dir == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState()
					: super.updateShape(s, level, ticks, pos, dir, other, otherState, r);
		}
	}

	/** Use it and your ring drinks it: a quarter of a full charge. */
	private static final class Helium extends Item {
		Helium(Properties p) {
			super(p);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			if (!(player instanceof ServerPlayer server)) return InteractionResult.SUCCESS;
			ItemStack ring = RingFlight.findRing(server);
			if (ring.isEmpty() || PowerRingItem.getCharge(ring) >= PowerRingItem.MAX_CHARGE) return InteractionResult.PASS;
			PowerRingItem.setCharge(ring, PowerRingItem.getCharge(ring) + PowerRingItem.MAX_CHARGE / 4);
			player.getItemInHand(hand).consume(1, player);
			level.playSound(null, player.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1f, 1.3f);
			return InteractionResult.SUCCESS;
		}
	}
}
