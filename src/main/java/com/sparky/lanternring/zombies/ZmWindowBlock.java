package com.sparky.lanternring.zombies;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 🧟 ZOMBIEMOD: a boarded window of the round mode. Up to six boards ({@code barricade.boards}); zombies come in from
 * outside, stand at it and tear a board off every {@code barricade.tear_every} s (it falls with a crack and splinters),
 * then climb through once none are left. Use it (right-click, no item) to nail a board back, one every
 * {@code barricade.repair_every} s, for {@code points.board} while a zombies game runs (capped each round).
 * While it has a board it stops everything up to 1.5 blocks high, so a zombie cannot jump it; with none it is open.
 */
public class ZmWindowBlock extends Block {
	public static final IntegerProperty BOARDS = IntegerProperty.create("boards", 0, 6);
	/** Which way the wall it sits in runs. */
	public static final net.minecraft.world.level.block.state.properties.EnumProperty<net.minecraft.core.Direction.Axis> AXIS = net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_AXIS;
	private static final VoxelShape CLOSED = Block.box(0, 0, 0, 16, 24, 16);
	private static final VoxelShape FRAME = Block.box(0, 0, 0, 16, 16, 16);

	public ZmWindowBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(BOARDS, 6).setValue(AXIS, net.minecraft.core.Direction.Axis.X));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BOARDS, AXIS);
	}

	/** Placed across the way the player looks. */
	@Override
	public BlockState getStateForPlacement(net.minecraft.world.item.context.BlockPlaceContext context) {
		return defaultBlockState().setValue(AXIS, context.getHorizontalDirection().getClockWise().getAxis());
	}

	@Override
	protected BlockState rotate(BlockState state, net.minecraft.world.level.block.Rotation rotation) {
		return rotation == net.minecraft.world.level.block.Rotation.NONE || rotation == net.minecraft.world.level.block.Rotation.CLOCKWISE_180 ? state
				: state.setValue(AXIS, state.getValue(AXIS) == net.minecraft.core.Direction.Axis.X ? net.minecraft.core.Direction.Axis.Z : net.minecraft.core.Direction.Axis.X);
	}

	public static boolean is(BlockState s) {
		return s.getBlock() instanceof ZmWindowBlock;
	}

	/** Boards on the window at {@code pos}, or 0 if it is not one. */
	public static int boards(Level level, BlockPos pos) {
		BlockState s = level.getBlockState(pos);
		return is(s) ? s.getValue(BOARDS) : 0;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(BOARDS) > 0 ? CLOSED : Shapes.empty();
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return FRAME;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return state.getValue(BOARDS) == 0;
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	/** A zombie tears one board off: the crack, the splinters thrown inward, the board gone. */
	public static void tear(ServerLevel level, BlockPos pos, Rotwalker by) {
		BlockState s = level.getBlockState(pos);
		if (!is(s) || s.getValue(BOARDS) == 0) return;
		level.setBlock(pos, s.setValue(BOARDS, s.getValue(BOARDS) - 1), 3);
		level.playSound(null, pos, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.7f, 1.1f + level.getRandom().nextFloat() * 0.3f);
		level.playSound(null, pos, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1f, 0.8f);
		var c = net.minecraft.world.phys.Vec3.atCenterOf(pos);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.SPRUCE_PLANKS.defaultBlockState()), c.x, c.y + 0.2, c.z, 18, 0.35, 0.3, 0.35, 0.15);
	}

	/** One board back (the player's use, or a test's repair). True when one went on. */
	public static boolean repair(ServerLevel level, BlockPos pos, ServerPlayer by) {
		BlockState s = level.getBlockState(pos);
		if (!is(s) || s.getValue(BOARDS) >= 6) return false;
		level.setBlock(pos, s.setValue(BOARDS, s.getValue(BOARDS) + 1), 3);
		level.playSound(null, pos, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1f, 1.0f);
		level.playSound(null, pos, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.25f, 1.9f);
		var c = net.minecraft.world.phys.Vec3.atCenterOf(pos);
		level.sendParticles(ParticleTypes.CRIT, c.x, c.y + 0.3, c.z, 5, 0.3, 0.2, 0.3, 0.05);
		ZombieGame g = by == null ? null : ZombieGame.of(by);
		if (g != null) g.boardBack(by);
		return true;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(level instanceof ServerLevel server) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
		ZombieGame g = ZombieGame.of(sp);
		if (g != null && !g.canRepair(sp)) return InteractionResult.CONSUME;
		if (!repair(server, pos, sp)) {
			sp.sendOverlayMessage(Component.translatable("message.lanternring.zm_window_full"));
			return InteractionResult.CONSUME;
		}
		return InteractionResult.SUCCESS;
	}
}
