package com.sparky.lanternring.block;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * 🕳 BLOCKHOLES: a block rounds have cut into. Its block entity keeps the block it was and what is left of it; the client draws
 * that block's own faces on the cuboids left (CarvedRenderer), and its shape is exactly those cuboids, so a hole you can see
 * through you can walk an eye, a round or a mob's sight through. Mined, it drops what the real block drops and digs as fast.
 */
public class CarvedBlock extends BaseEntityBlock {
	public CarvedBlock(Properties properties) {
		super(properties);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CarvedBlockEntity(pos, state);
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return RenderShape.INVISIBLE;
	}

	private static CarvedBlockEntity of(BlockGetter level, BlockPos pos) {
		return level.getBlockEntity(pos) instanceof CarvedBlockEntity c ? c : null;
	}

	/** The block this was, or the carved block itself when there is no telling. */
	public static BlockState real(BlockGetter level, BlockPos pos, BlockState s) {
		CarvedBlockEntity c = s.getBlock() instanceof CarvedBlock ? of(level, pos) : null;
		return c == null ? s : c.real();
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		CarvedBlockEntity c = of(level, pos);
		return c == null ? Shapes.block() : c.shape();
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}

	@Override
	protected VoxelShape getVisualShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return getShape(state, level, pos, context);
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state) {
		return Shapes.empty();
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state) {
		return true;
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		CarvedBlockEntity c = of(level, pos);
		return c == null ? super.getDestroyProgress(state, player, level, pos) : c.real().getDestroyProgress(player, level, pos);
	}

	/** Mined, blown up or pushed out, it drops what the block it was drops. */
	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		return params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CarvedBlockEntity c ? c.real().getDrops(params) : List.of();
	}

	@Override
	protected ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state, boolean data) {
		CarvedBlockEntity c = of(level, pos);
		return c == null ? ItemStack.EMPTY : new ItemStack(c.real().getBlock());
	}
}
