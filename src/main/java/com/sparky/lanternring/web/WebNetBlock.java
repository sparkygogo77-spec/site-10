package com.sparky.lanternring.web;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The web-shooter's safety net (J, 28 Nov: "shooting a web into a hole makes a safety net with no
 * fall damage"; "it is tough: you nearly bounce off it, like a very strong sponge"). A thin sheet of
 * web across the middle of the block: landing on it never hurts, you bounce back up off it (its
 * bounce is set on the block's properties), and it lets go of itself after {@link #LIFE} ticks.
 */
public class WebNetBlock extends Block {
	/** How long a net lasts, ticks (30 s). */
	public static final int LIFE = 600;
	private static final VoxelShape SHEET = Block.box(0, 7, 0, 16, 9, 16);

	public WebNetBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHEET;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, double fallDistance) {
		// No fall damage, ever (Block.fallOn would hurt).
		entity.resetFallDistance();
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
	}
}
