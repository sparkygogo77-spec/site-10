package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.zombies.Guns;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 🔧 GUNBENCH: the gun bench, two blocks wide. Right click with a gun lays it on the bench and opens it large; with an empty hand
 * opens the gun that lies there; sneaking with an empty hand takes it back. FACING looks at whoever stands before it; the left
 * half ({@link #MAIN}) holds the gun.
 */
public class GunBenchBlock extends BaseEntityBlock {
	public static final EnumProperty<Direction> FACING = HorizontalDirectionalBlock.FACING;
	public static final BooleanProperty MAIN = BooleanProperty.create("main");
	private static final VoxelShape TOP = Block.box(0, 0, 0, 16, 15, 16);

	public GunBenchBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(MAIN, true));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, MAIN);
	}

	/** From one half to the other: right of the left half, as seen by whoever stands before it. */
	public static Direction toOther(BlockState s) {
		Direction right = s.getValue(FACING).getCounterClockWise();
		return s.getValue(MAIN) ? right : right.getOpposite();
	}

	public static BlockPos main(BlockPos pos, BlockState s) {
		return s.getValue(MAIN) ? pos : pos.relative(toOther(s));
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		BlockState s = defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
		BlockPos other = ctx.getClickedPos().relative(toOther(s));
		return ctx.getLevel().getBlockState(other).canBeReplaced(ctx) && ctx.getLevel().getWorldBorder().isWithinBounds(other) ? s : null;
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity by, ItemStack stack) {
		super.setPlacedBy(level, pos, state, by, stack);
		if (!level.isClientSide()) level.setBlock(pos.relative(toOther(state)), state.setValue(MAIN, false), 3);
	}

	@Override
	protected BlockState updateShape(BlockState state, LevelReader level, ScheduledTickAccess ticks, BlockPos pos, Direction way, BlockPos next, BlockState there, RandomSource random) {
		// Half a bench is none.
		if (way == toOther(state) && !(there.is(this) && there.getValue(MAIN) != state.getValue(MAIN))) return Blocks.AIR.defaultBlockState();
		return super.updateShape(state, level, ticks, pos, way, next, there, random);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// In creative no bench drops, whichever half is broken (the gun on it still does).
		if (!level.isClientSide() && player.preventsBlockDrops() && !state.getValue(MAIN)) {
			BlockPos main = main(pos, state);
			if (level.getBlockState(main).is(this)) level.setBlock(main, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
		}
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return state.getValue(MAIN) ? new GunBenchBlockEntity(pos, state) : null;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return TOP;
	}

	@Override
	protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
		if (hand != InteractionHand.MAIN_HAND || Guns.of(stack) == null) return InteractionResult.TRY_WITH_EMPTY_HAND;
		if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
		BlockPos main = main(pos, state);
		if (!(level.getBlockEntity(main) instanceof GunBenchBlockEntity b)) return InteractionResult.FAIL;
		// The gun that lay there goes to the hand that brings another.
		ItemStack was = b.gun();
		b.put(stack.copy());
		p.setItemInHand(hand, was);
		level.playSound(null, main, SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.BLOCKS, 0.8f, 0.8f);
		open(p, main);
		return InteractionResult.SUCCESS;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!(player instanceof ServerPlayer p)) return InteractionResult.SUCCESS;
		BlockPos main = main(pos, state);
		if (!(level.getBlockEntity(main) instanceof GunBenchBlockEntity b)) return InteractionResult.FAIL;
		if (b.gun().isEmpty()) p.sendOverlayMessage(Component.translatable("message.lanternring.gun_bench_empty"));
		else if (player.isSecondaryUseActive()) b.give(p);
		else open(p, main);
		return InteractionResult.SUCCESS;
	}

	private static void open(ServerPlayer p, BlockPos main) {
		if (ServerPlayNetworking.canSend(p, BenchNet.Open.TYPE)) ServerPlayNetworking.send(p, new BenchNet.Open(main));
	}
}
