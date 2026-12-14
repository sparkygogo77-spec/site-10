package com.sparky.lanternring.gunbench;

import com.mojang.serialization.MapCodec;
import com.sparky.lanternring.zombies.GunSpec;
import com.sparky.lanternring.zombies.ZombieRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.Vec3;

/** 🔧 GUNBENCH: a target with ten rings. A round on its face rings it, lights it for a moment and says the ring, how far it was and what it would have done. */
public class TargetBlock extends HorizontalDirectionalBlock {
	public static final BooleanProperty LIT = BooleanProperty.create("lit");

	public TargetBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(LIT, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, LIT);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext ctx) {
		return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		if (state.getValue(LIT)) level.setBlock(pos, state.setValue(LIT, false), 3);
	}

	/** The ring a spot of the face is in: 10 in the middle, 1 at the rim. */
	public static int ring(BlockState state, BlockPos pos, Vec3 at) {
		Vec3 d = at.subtract(Vec3.atCenterOf(pos));
		double across = state.getValue(FACING).getAxis() == Direction.Axis.X ? d.z : d.x;
		return Math.max(1, 10 - (int) (Math.hypot(across, d.y) / 0.05));
	}

	/** A round met it. */
	public static void hit(ServerLevel level, ServerPlayer shooter, BlockPos pos, BlockState state, Direction face, Vec3 at, GunSpec gun, double damageX, double far) {
		if (face != state.getValue(FACING)) return;
		int ring = ring(state, pos, at);
		level.setBlock(pos, state.setValue(LIT, true), 3);
		level.scheduleTick(pos, state.getBlock(), 5);
		level.playSound(null, pos, ring == 10 ? SoundEvents.NOTE_BLOCK_BELL.value() : SoundEvents.NOTE_BLOCK_XYLOPHONE.value(), SoundSource.BLOCKS, 1.4f, 0.6f + ring * 0.08f);
		if (shooter != null) shooter.sendOverlayMessage(Component.translatable(ring == 10 ? "message.lanternring.target_middle" : "message.lanternring.target", ring, (int) Math.round(far),
				(int) Math.round(ZombieRules.damageAt(far, gun, false) * damageX)).withStyle(ring >= 8 ? ChatFormatting.GREEN : ring >= 5 ? ChatFormatting.YELLOW : ChatFormatting.WHITE));
	}
}
