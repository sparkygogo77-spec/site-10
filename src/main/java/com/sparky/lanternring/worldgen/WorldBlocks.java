package com.sparky.lanternring.worldgen;

import com.sparky.lanternring.LanternRing;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ColorRGBA;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ColoredFallingBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TransparentBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The blocks the new biomes are dressed with. */
public final class WorldBlocks {
	public static final List<Item> ITEMS = new ArrayList<>();

	public static final Block BLACK_SAND = block("black_sand", p -> new ColoredFallingBlock(new ColorRGBA(0xFF2B2A30), p),
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(0.5f).sound(SoundType.SAND));
	public static final Block LANTERN_CRYSTAL = block("lantern_crystal", Crystal::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.EMERALD).strength(1.5f).sound(SoundType.AMETHYST).noOcclusion()
					.lightLevel(s -> 7).requiresCorrectToolForDrops().isRedstoneConductor(Blocks::never).isSuffocating(Blocks::never));
	public static final Block VENT_ROCK = block("vent_rock", Vent::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_BLACK).strength(1.5f, 6f).sound(SoundType.BASALT)
					.lightLevel(s -> 9).requiresCorrectToolForDrops());
	public static final Block HEATHER = block("heather", p -> new Growth(p, 13), plant(MapColor.COLOR_PURPLE, SoundType.GRASS, 0));
	public static final Block CRYSTAL_BUD = block("crystal_bud", p -> new Growth(p, 11), plant(MapColor.EMERALD, SoundType.AMETHYST_CLUSTER, 5));
	public static final Block TUBE_WORMS = block("tube_worms", p -> new Growth(p, 15), plant(MapColor.COLOR_RED, SoundType.CORAL_BLOCK, 3));
	public static final Block GLOW_POLYP = block("glow_polyp", p -> new Growth(p, 12), plant(MapColor.COLOR_CYAN, SoundType.CORAL_BLOCK, 10));

	// 🐋 Deep life: what grows at each depth, the hot floor, and the stone of the drowned gate.
	public static final Block SEA_FAN = block("sea_fan", p -> new Growth(p, 14), plant(MapColor.COLOR_PINK, SoundType.CORAL_BLOCK, 0));
	public static final Block ANEMONE = block("anemone", p -> new Growth(p, 9), plant(MapColor.COLOR_ORANGE, SoundType.CORAL_BLOCK, 4));
	public static final Block WHIP_CORAL = block("whip_coral", p -> new Growth(p, 16), plant(MapColor.COLOR_RED, SoundType.CORAL_BLOCK, 0));
	public static final Block GLASS_SPONGE = block("glass_sponge", p -> new Growth(p, 14), plant(MapColor.SNOW, SoundType.GLASS, 5));
	public static final Block SEA_PEN = block("sea_pen", p -> new Growth(p, 15), plant(MapColor.COLOR_PURPLE, SoundType.CORAL_BLOCK, 9));
	public static final Block EMBER_ROCK = block("ember_rock", Ember::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.FIRE).strength(1.5f, 6f).sound(SoundType.BASALT).lightLevel(s -> 11).requiresCorrectToolForDrops());
	public static final Block DROWNED_STONE = block("drowned_stone", Block::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.WARPED_NYLIUM).strength(30f, 1200f).sound(SoundType.DEEPSLATE_TILES).requiresCorrectToolForDrops());
	public static final Block DROWNED_RUNE = block("drowned_rune", Block::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(30f, 1200f).sound(SoundType.DEEPSLATE_TILES).lightLevel(s -> 8).requiresCorrectToolForDrops());
	public static final Block SLEEPER_ALTAR = block("sleeper_altar", com.sparky.lanternring.sea.SleeperAltar::new,
			BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_CYAN).strength(-1f, 3600000f).noLootTable().sound(SoundType.DEEPSLATE_TILES)
					.lightLevel(s -> s.getValue(com.sparky.lanternring.sea.SleeperAltar.STAR) ? 14 : 4).noOcclusion());

	private WorldBlocks() {
	}

	private static BlockBehaviour.Properties plant(MapColor color, SoundType sound, int light) {
		return BlockBehaviour.Properties.of().mapColor(color).noCollision().instabreak().sound(sound).lightLevel(s -> light)
				.pushReaction(PushReaction.POPPED);
	}

	private static Block block(String name, Function<BlockBehaviour.Properties, Block> factory, BlockBehaviour.Properties props) {
		Block b = Registry.register(BuiltInRegistries.BLOCK, key(Registries.BLOCK, name),
				factory.apply(props.setId(key(Registries.BLOCK, name))));
		ResourceKey<Item> k = key(Registries.ITEM, name);
		ITEMS.add(Registry.register(BuiltInRegistries.ITEM, k, new BlockItem(b, new Item.Properties().useBlockDescriptionPrefix().setId(k))));
		return b;
	}

	private static <T> ResourceKey<T> key(ResourceKey<Registry<T>> registry, String name) {
		return ResourceKey.create(registry, LanternRing.id(name));
	}

	static void init() {
	}

	private static final class Crystal extends TransparentBlock {
		Crystal(Properties p) {
			super(p);
		}
	}

	/** The glowing throat of a black smoker: dark plumes pour up while there is water above it. */
	private static final class Vent extends Block {
		Vent(Properties p) {
			super(p);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource r) {
			if (!level.getFluidState(pos.above()).is(Fluids.WATER)) return;
			for (int i = 0; i < 3; i++) {
				level.addParticle(ParticleTypes.SQUID_INK, pos.getX() + 0.3 + r.nextDouble() * 0.4, pos.getY() + 1.1,
						pos.getZ() + 0.3 + r.nextDouble() * 0.4, (r.nextDouble() - 0.5) * 0.03, 0.12 + r.nextDouble() * 0.1, (r.nextDouble() - 0.5) * 0.03);
			}
			level.addParticle(ParticleTypes.BUBBLE_COLUMN_UP, pos.getX() + r.nextDouble(), pos.getY() + 1.2, pos.getZ() + r.nextDouble(), 0, 0.1, 0);
		}
	}

	/** The floor over the world's fire: cracks that glow, and burn whoever walks on them. No bubbles that drag you down, unlike magma. */
	private static final class Ember extends Block {
		Ember(Properties p) {
			super(p);
		}

		@Override
		public void stepOn(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.Entity e) {
			if (!e.isSteppingCarefully() && e instanceof net.minecraft.world.entity.LivingEntity && !(e instanceof com.sparky.lanternring.sea.SeaCreature)) e.hurt(level.damageSources().hotFloor(), 1f);
			super.stepOn(level, pos, state, e);
		}

		@Override
		public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource r) {
			if (r.nextInt(5) == 0 && level.getFluidState(pos.above()).is(Fluids.WATER)) level.addParticle(ParticleTypes.BUBBLE, pos.getX() + r.nextDouble(), pos.getY() + 1.05, pos.getZ() + r.nextDouble(), 0, 0.15, 0);
		}
	}

	/** A small plant or animal that stands on any solid top, in air or under water. */
	private static final class Growth extends VegetationBlock implements SimpleWaterloggedBlock {
		private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
		private final VoxelShape shape;

		Growth(Properties p, int height) {
			super(p);
			shape = Block.box(2, 0, 2, 14, height, 14);
			registerDefaultState(stateDefinition.any().setValue(WATERLOGGED, false));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(WATERLOGGED);
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return shape;
		}

		@Override
		protected boolean mayPlaceOn(BlockState below, BlockGetter level, BlockPos pos) {
			return below.isFaceSturdy(level, pos, Direction.UP) && !below.is(BlockTags.LEAVES);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext ctx) {
			return defaultBlockState().setValue(WATERLOGGED, ctx.getLevel().getFluidState(ctx.getClickedPos()).is(Fluids.WATER));
		}

		@Override
		protected FluidState getFluidState(BlockState s) {
			return s.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(s);
		}

		@Override
		protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir,
				BlockPos other, BlockState otherState, RandomSource r) {
			if (s.getValue(WATERLOGGED)) ticks.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
			BlockState next = super.updateShape(s, level, ticks, pos, dir, other, otherState, r);
			return next.isAir() && s.getValue(WATERLOGGED) ? Blocks.WATER.defaultBlockState() : next;
		}
	}
}
