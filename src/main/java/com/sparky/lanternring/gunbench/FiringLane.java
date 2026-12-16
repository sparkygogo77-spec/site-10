package com.sparky.lanternring.gunbench;

import com.sparky.lanternring.ModRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🔧 GUNBENCH: the firing lane beside a bench: five wide and {@link #LONG} long, targets at 5, 10 and 20 blocks, a line in the
 * floor at each, a wall of hay behind. It only goes where there is free room, and only its own blocks are taken away again.
 */
public final class FiringLane {
	public static final int LONG = 24, WIDE = 5, HIGH = 4;
	/** How far each target stands and in which of the five columns. */
	public static final int[][] TARGETS = {{5, 1}, {10, 3}, {20, 2}};

	private FiringLane() {
	}

	/** Where column {@code c} (0 to 4), {@code far} blocks on and {@code up} is: right of the bench, or left of it. */
	private static BlockPos at(GunBenchBlockEntity b, boolean right, int c, int far, int up) {
		Direction face = b.getBlockState().getValue(GunBenchBlock.FACING), side = face.getCounterClockWise();
		return b.getBlockPos().relative(side, right ? 2 + c : -1 - c).relative(face.getOpposite(), far).above(up);
	}

	/** The line he shoots from, or null without a lane. */
	public static Vec3 stand(GunBenchBlockEntity b) {
		return b.lane.isEmpty() ? null : Vec3.atBottomCenterOf(at(b, isRight(b), 2, 0, 0));
	}

	public static BlockPos target(GunBenchBlockEntity b, int i) {
		return at(b, isRight(b), TARGETS[i][1], TARGETS[i][0], 1);
	}

	private static boolean isRight(GunBenchBlockEntity b) {
		return b.lane.contains(at(b, true, 2, 20, 1));
	}

	private static boolean free(ServerLevel level, GunBenchBlockEntity b, boolean right) {
		for (int c = 0; c < WIDE; c++) for (int far = 0; far < LONG; far++) for (int up = 0; up < HIGH; up++) {
			BlockPos p = at(b, right, c, far, up);
			if (!level.isInWorldBounds(p) || !level.getBlockState(p).canBeReplaced()) return false;
		}
		return true;
	}

	/** Builds it to the right, else to the left; false when neither side has room. */
	public static boolean build(ServerLevel level, GunBenchBlockEntity b) {
		if (b.hasLane()) return true;
		boolean right = free(level, b, true);
		if (!right && !free(level, b, false)) return false;
		Map<BlockPos, BlockState> put = new LinkedHashMap<>();
		Direction toShooter = b.getBlockState().getValue(GunBenchBlock.FACING);
		for (int far = 0; far < LONG; far++) for (int c = 0; c < WIDE; c++) {
			boolean line = far == 0 || far == 5 || far == 10 || far == 20, edge = c == 0 || c == WIDE - 1;
			Block floor = edge && far % 6 == 2 ? Blocks.SEA_LANTERN : line ? Blocks.CONCRETE.yellow() : Blocks.POLISHED_ANDESITE;
			put.put(at(b, right, c, far, -1), floor.defaultBlockState());
			if (far >= LONG - 2) for (int up = 0; up < HIGH; up++) put.put(at(b, right, c, far, up), (far == LONG - 2 ? Blocks.HAY_BLOCK : Blocks.STONE_BRICKS).defaultBlockState());
			else if (edge && far > 0) put.put(at(b, right, c, far, 0), Blocks.DARK_OAK_SLAB.defaultBlockState());
		}
		for (int[] t : TARGETS) {
			put.put(at(b, right, t[1], t[0], 0), Blocks.DARK_OAK_FENCE.defaultBlockState());
			put.put(at(b, right, t[1], t[0], 1), ModRegistry.SHOOTING_TARGET.defaultBlockState().setValue(TargetBlock.FACING, toShooter));
		}
		put.forEach((p, s) -> {
			// Ground that is there stays.
			if (!level.getBlockState(p).canBeReplaced()) return;
			level.setBlock(p, s, 3);
			b.lane.add(p.immutable());
		});
		b.changed();
		return true;
	}

	public static void clear(ServerLevel level, GunBenchBlockEntity b) {
		for (int i = b.lane.size() - 1; i >= 0; i--) {
			BlockPos p = b.lane.get(i);
			if (ours(com.sparky.lanternring.block.CarvedBlock.real(level, p, level.getBlockState(p)))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
		}
		b.lane.clear();
	}

	private static boolean ours(BlockState s) {
		return s.is(ModRegistry.SHOOTING_TARGET) || s.is(Blocks.SEA_LANTERN) || s.is(Blocks.CONCRETE.yellow()) || s.is(Blocks.POLISHED_ANDESITE) || s.is(Blocks.HAY_BLOCK)
				|| s.is(Blocks.STONE_BRICKS) || s.is(Blocks.DARK_OAK_SLAB) || s.is(Blocks.DARK_OAK_FENCE);
	}
}
