package com.sparky.lanternring.drinks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * 🥤 TOOLKIT vending: the vending machine, two blocks tall like a door (the lower half keeps the machine's state). Its front:
 * six drinks on three shelves behind glass, and a column of controls with a screen, six buttons, a coin slot and the bin
 * below. Right click a button or a drink behind the glass to pick it; right click with a coin or an emerald to pay (on a
 * button: pick and pay in one); right click with an empty bottle to give it back (its coil fills by one).
 * <p>
 * Model coordinates (the {@code tools/drinks_assets.py} machine) are the machine facing north, in pixels: x 0..16 across, y
 * 0..32 up, front at z 0. Low x is the viewer's right.
 */
public class VendingMachineBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;
	/** The buttons' middles: odd numbers on the left column (as seen), rows from the top. */
	public static final float[][] BUTTONS = {{3.75f, 21.25f}, {2.25f, 21.25f}, {3.75f, 19f}, {2.25f, 19f}, {3.75f, 16.75f}, {2.25f, 16.75f}};

	public VendingMachineBlock(Properties p) {
		super(p);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
		b.add(FACING, HALF);
	}

	public static BlockPos lower(BlockPos pos, BlockState s) {
		return s.getValue(HALF) == DoubleBlockHalf.LOWER ? pos : pos.below();
	}

	/** Puts a whole machine (both halves) at pos facing that way, with no neighbour updates: for towns and bases. */
	public static VendingMachineBlockEntity place(LevelAccessor level, BlockPos pos, Direction facing) {
		BlockState s = Drinks.VENDING_MACHINE.defaultBlockState().setValue(FACING, facing);
		level.setBlock(pos, s.setValue(HALF, DoubleBlockHalf.LOWER), Block.UPDATE_CLIENTS);
		level.setBlock(pos.above(), s.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_CLIENTS);
		return level.getBlockEntity(pos) instanceof VendingMachineBlockEntity be ? be : null;
	}

	/** Blockstate y turn of the model: north 0, east 90, south 180, west 270. */
	public static int turn(Direction facing) {
		return ((int) facing.toYRot() + 180) % 360;
	}

	/** A model point (pixels, facing north) of the machine whose lower half is at pos, in the world. */
	public static Vec3 toWorld(BlockPos pos, Direction facing, double x, double y, double z) {
		double mx = x / 16, mz = z / 16, wx, wz;
		switch (facing) {
			case EAST -> {
				wx = 1 - mz;
				wz = mx;
			}
			case SOUTH -> {
				wx = 1 - mx;
				wz = 1 - mz;
			}
			case WEST -> {
				wx = mz;
				wz = 1 - mx;
			}
			default -> {
				wx = mx;
				wz = mz;
			}
		}
		return new Vec3(pos.getX() + wx, pos.getY() + y / 16, pos.getZ() + wz);
	}

	/** Where on the front a click landed: model pixels (x, y), y from the lower half's floor; null off the front. */
	public static float[] front(BlockPos lower, Direction facing, BlockHitResult hit) {
		if (hit.getDirection() != facing) return null;
		Vec3 l = hit.getLocation().subtract(lower.getX(), lower.getY(), lower.getZ());
		double dx = l.x, dz = l.z, mx;
		switch (facing) {
			case EAST -> mx = dz;
			case SOUTH -> mx = 1 - dx;
			case WEST -> mx = 1 - dz;
			default -> mx = dx;
		}
		return new float[] {(float) (mx * 16), (float) (l.y * 16)};
	}

	/** Which drink a point on the front means: a button, or a drink behind the glass; -1 for neither. */
	public static int slotAt(float[] p) {
		if (p == null) return -1;
		for (int i = 0; i < BUTTONS.length; i++) if (Math.abs(p[0] - BUTTONS[i][0]) <= 0.75f && Math.abs(p[1] - BUTTONS[i][1]) <= 1.1f) return i;
		if (p[0] >= 5.5f && p[0] <= 14.5f && p[1] >= 7 && p[1] <= 27.5f) {
			int col = p[0] >= 10 ? 0 : 1, row = p[1] >= 21 ? 0 : p[1] >= 14 ? 1 : 2;
			return row * 2 + col;
		}
		return -1;
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockPos pos = ctx.getClickedPos();
		Level level = ctx.getLevel();
		if (pos.getY() >= level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(ctx)) return null;
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
		super.setPlacedBy(level, pos, state, by, stack);
		if (!level.isClientSide()) level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction way, BlockPos next, BlockState there, RandomSource random) {
		// Half a machine is none.
		DoubleBlockHalf half = state.getValue(HALF);
		if (way == (half == DoubleBlockHalf.LOWER ? Direction.UP : Direction.DOWN) && !(there.is(this) && there.getValue(HALF) != half)) return Blocks.AIR.defaultBlockState();
		return super.updateShape(state, level, ticks, pos, way, next, there, random);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// In creative nothing drops, whichever half is broken; in survival the lower half drops the one machine.
		if (!level.isClientSide() && player.preventsBlockDrops() && state.getValue(HALF) == DoubleBlockHalf.UPPER) {
			BlockPos low = pos.below();
			if (level.getBlockState(low).is(this)) level.setBlock(low, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		// Both halves have one (a block either has block entities or not, whatever its state); only the lower one's is used.
		return new VendingMachineBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide() || state.getValue(HALF) != DoubleBlockHalf.LOWER) return null;
		return createTickerHelper(type, Drinks.VENDING_ENTITY, VendingMachineBlockEntity::serverTick);
	}

	private static VendingMachineBlockEntity machine(Level level, BlockPos pos, BlockState state) {
		return level.getBlockEntity(lower(pos, state)) instanceof VendingMachineBlockEntity be ? be : null;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		boolean money = Drinks.pays(stack);
		Drink empty = Drinks.emptyOf(stack);
		if (!money && empty == null) return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		VendingMachineBlockEntity be = machine(level, pos, state);
		if (be == null) return InteractionResult.FAIL;
		if (empty != null) {
			be.deposit(player, hand, empty);
			return InteractionResult.SUCCESS;
		}
		int slot = slotAt(front(lower(pos, state), state.getValue(FACING), hit));
		// On a button or a drink: pick it and pay in one.
		if (slot >= 0 && !be.busy() && slot != be.selected()) {
			be.select(player, slot);
			if (be.stock(slot) <= 0) return InteractionResult.SUCCESS;
		}
		be.pay(player, hand);
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		int slot = slotAt(front(lower(pos, state), state.getValue(FACING), hit));
		if (slot < 0) {
			if (hit.getDirection() != state.getValue(FACING)) return InteractionResult.PASS;
			if (player instanceof ServerPlayer sp) sp.sendOverlayMessage(Component.translatable("message.lanternring.vending.how"));
			return InteractionResult.SUCCESS;
		}
		if (level.isClientSide()) return InteractionResult.SUCCESS;
		VendingMachineBlockEntity be = machine(level, pos, state);
		if (be != null) be.select(player, slot);
		return InteractionResult.SUCCESS;
	}
}
