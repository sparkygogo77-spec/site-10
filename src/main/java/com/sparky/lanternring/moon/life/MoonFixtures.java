package com.sparky.lanternring.moon.life;

import com.sparky.lanternring.RingPowers;
import com.sparky.lanternring.WhatsNew;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The moon base's blocks that do something: lights, launch pads, girders to climb, doors of light, a flag for each crew member. */
final class MoonFixtures {
	private MoonFixtures() {
	}

	/** A small lamp that stands on the ground. */
	static final class Low extends Block {
		private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 6, 11);

		Low(Properties p) {
			super(p);
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return SHAPE;
		}

		@Override
		protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
			return Block.canSupportCenter(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos other, BlockState otherState, RandomSource r) {
			return dir == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : s;
		}
	}

	/**
	 * Step on it and it throws you up: 6, 12, 20 or 30 blocks, whatever the gravity (use it to change). It sends you the way
	 * you were going, so a row of them is a road. Sneak to stand on it.
	 */
	static final class Launch extends Block {
		static final IntegerProperty HEIGHT = IntegerProperty.create("height", 1, 4);
		private static final int[] BLOCKS = {0, 6, 12, 20, 30};

		Launch(Properties p) {
			super(p);
			registerDefaultState(defaultBlockState().setValue(HEIGHT, 2));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(HEIGHT);
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel) {
				BlockState next = s.cycle(HEIGHT);
				level.setBlock(pos, next, Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.COPPER_BULB_TURN_ON, SoundSource.BLOCKS, 0.8f, 0.7f + 0.2f * next.getValue(HEIGHT));
				if (player instanceof ServerPlayer p) p.sendOverlayMessage(Component.literal("Throws " + BLOCKS[next.getValue(HEIGHT)] + " blocks up"));
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void stepOn(Level level, BlockPos pos, BlockState s, Entity e) {
			super.stepOn(level, pos, s, e);
			if (!(level instanceof ServerLevel server) || !(e instanceof LivingEntity) || e.isSteppingCarefully() || e.getDeltaMovement().y > 0.2) return;
			if (e instanceof Player p && p.getAbilities().flying) return;
			Vec3 going = e.getKnownMovement().multiply(1, 0, 1);
			if (going.length() > 0.8) going = going.normalize().scale(0.8);
			e.setDeltaMovement(going.x * 1.6, speed(e.getGravity(), BLOCKS[s.getValue(HEIGHT)]), going.z * 1.6);
			e.setOnGround(false);
			e.resetFallDistance();
			RingPowers.syncVelocity(e);
			server.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.getX(), pos.getY() + 1.1, e.getZ(), 14, 0.3, 0.1, 0.3, 0);
			server.sendParticles(ParticleTypes.CLOUD, e.getX(), pos.getY() + 1.1, e.getZ(), 10, 0.25, 0.05, 0.25, 0.05);
			server.playSound(null, pos, SoundEvents.WIND_CHARGE_BURST.value(), SoundSource.BLOCKS, 0.9f, 0.8f + 0.1f * s.getValue(HEIGHT));
			if (e instanceof ServerPlayer p) WhatsNew.done(p, "moon.launch");
		}

		/** Straight up this fast reaches {@code height}, drag and all. */
		static double speed(double gravity, double height) {
			double low = 0, high = 12;
			for (int i = 0; i < 30; i++) {
				double v = (low + high) / 2, y = 0;
				for (double u = v; u > 0; u = (u - gravity) * 0.98) y += u;
				if (y < height) low = v;
				else high = v;
			}
			return high;
		}
	}

	/** An open truss: light through it, and you climb it like a ladder (it is on the game's climbable tag). */
	static final class Girder extends Block {
		private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 16, 14);

		Girder(Properties p) {
			super(p);
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return Shapes.block();
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return SHAPE;
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState s) {
			return true;
		}
	}

	/** A sheet of hard light across a doorway: people walk through it, nothing else does. */
	static final class LightDoor extends Block {
		static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.HORIZONTAL_AXIS;
		private static final VoxelShape X = Block.box(6.5, 0, 0, 9.5, 16, 16), Z = Block.box(0, 0, 6.5, 16, 16, 9.5);

		LightDoor(Properties p) {
			super(p);
			registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Z));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(AXIS);
		}

		@Override
		public BlockState getStateForPlacement(BlockPlaceContext c) {
			return defaultBlockState().setValue(AXIS, c.getHorizontalDirection().getAxis());
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return s.getValue(AXIS) == Direction.Axis.X ? X : Z;
		}

		@Override
		protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return ctx instanceof EntityCollisionContext e && e.getEntity() instanceof Player ? Shapes.empty() : getShape(s, level, pos, ctx);
		}

		@Override
		protected boolean propagatesSkylightDown(BlockState s) {
			return true;
		}

		@Override
		protected boolean skipRendering(BlockState s, BlockState other, Direction dir) {
			return other.is(this) && other.getValue(AXIS) == s.getValue(AXIS) && dir.getAxis() != s.getValue(AXIS);
		}
	}

	/** One player's flag. The landing ground plants one for each who has landed, in a colour of their own; dye changes it. */
	static final class CrewFlag extends Block {
		static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
		private static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 16, 11);

		CrewFlag(Properties p) {
			super(p);
			registerDefaultState(defaultBlockState().setValue(COLOR, DyeColor.LIME));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
			b.add(COLOR);
		}

		@Override
		protected InteractionResult useItemOn(ItemStack held, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
			DyeColor dye = held.get(net.minecraft.core.component.DataComponents.DYE);
			if (dye == null || s.getValue(COLOR) == dye) return super.useItemOn(held, s, level, pos, player, hand, hit);
			if (!level.isClientSide()) {
				level.setBlock(pos, s.setValue(COLOR, dye), Block.UPDATE_ALL);
				level.playSound(null, pos, SoundEvents.DYE_USE, SoundSource.BLOCKS, 1f, 1f);
				held.consume(1, player);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
			return SHAPE;
		}

		@Override
		protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
			return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
		}

		@Override
		protected BlockState updateShape(BlockState s, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction dir, BlockPos other, BlockState otherState, RandomSource r) {
			return dir == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : s;
		}
	}
}
