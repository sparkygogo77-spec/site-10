package com.sparky.lanternring.toolkit;

import com.sparky.lanternring.block.CarvedBlock;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 🪚 TOOLKIT: finds the tree a cut log belongs to and drops it as a {@link FallingTree}. A tree is the logs joined to the cut
 * one at or above it (corners count, so branches come too) with natural leaves on them; a log with no leaves round it (a
 * house beam, a log wall) is only that log. The cut layer goes (a thick trunk is cut right through), the stump below stays.
 */
public final class TreeFell {
	public static final int MAX_LOGS = 320, MAX_LEAVES = 1100;

	private TreeFell() {
	}

	/** What is really at pos (a cut log is still a log). */
	public static BlockState real(ServerLevel level, BlockPos pos) {
		return CarvedBlock.real(level, pos, level.getBlockState(pos));
	}

	public static boolean isLog(ServerLevel level, BlockPos pos) {
		return real(level, pos).is(BlockTags.LOGS);
	}

	private static boolean naturalLeaves(BlockState s) {
		if (!s.is(BlockTags.LEAVES)) return false;
		return !s.hasProperty(LeavesBlock.PERSISTENT) || !s.getValue(LeavesBlock.PERSISTENT);
	}

	/** The tree at a cut log: its logs (cut layer first) and leaves, or null when it is not a standing tree. */
	public record Tree(BlockPos cut, List<BlockPos> layer, List<BlockPos> logs, List<BlockPos> leaves, int top) {
	}

	public static Tree find(ServerLevel level, BlockPos cut) {
		if (!isLog(level, cut)) return null;
		Set<BlockPos> seen = new HashSet<>();
		List<BlockPos> logs = new ArrayList<>(), layer = new ArrayList<>();
		ArrayDeque<BlockPos> q = new ArrayDeque<>();
		q.add(cut);
		seen.add(cut);
		int top = cut.getY();
		while (!q.isEmpty() && logs.size() < MAX_LOGS) {
			BlockPos p = q.poll();
			if (p.getY() == cut.getY() && p.distManhattan(cut) <= 2 && Math.abs(p.getX() - cut.getX()) <= 1 && Math.abs(p.getZ() - cut.getZ()) <= 1) layer.add(p);
			else logs.add(p);
			top = Math.max(top, p.getY());
			for (int dx = -1; dx <= 1; dx++)
				for (int dy = 0; dy <= 1; dy++)
					for (int dz = -1; dz <= 1; dz++) {
						if (dx == 0 && dy == 0 && dz == 0) continue;
						BlockPos n = p.offset(dx, dy, dz);
						if (n.getY() < cut.getY() || seen.contains(n)) continue;
						// Joined on the cut layer only through the trunk itself, never across to a neighbour's roots.
						if (n.getY() == cut.getY() && (Math.abs(n.getX() - cut.getX()) > 1 || Math.abs(n.getZ() - cut.getZ()) > 1)) continue;
						if (!isLog(level, n)) continue;
						seen.add(n);
						q.add(n);
					}
		}
		if (logs.isEmpty()) return null;
		// Natural leaves within a few blocks of its logs.
		List<BlockPos> leaves = new ArrayList<>();
		Map<BlockPos, Integer> dist = new HashMap<>();
		ArrayDeque<BlockPos> lq = new ArrayDeque<>();
		for (BlockPos p : logs) {
			dist.put(p, 0);
			lq.add(p);
		}
		while (!lq.isEmpty() && leaves.size() < MAX_LEAVES) {
			BlockPos p = lq.poll();
			int d = dist.get(p);
			if (d >= 5) continue;
			for (var dir : net.minecraft.core.Direction.values()) {
				BlockPos n = p.relative(dir);
				if (dist.containsKey(n) || n.getY() <= cut.getY()) continue;
				BlockState s = level.getBlockState(n);
				if (!naturalLeaves(s)) continue;
				dist.put(n, d + 1);
				leaves.add(n);
				lq.add(n);
			}
		}
		if (leaves.size() < 4) return null;
		return new Tree(cut, layer, logs, leaves, top);
	}

	/**
	 * Fells the tree at {@code cut} toward {@code way} (horizontal). Returns the falling tree, or null when there is no tree
	 * there (the caller breaks the one log).
	 */
	public static FallingTree fell(ServerLevel level, BlockPos cut, Vec3 way, ServerPlayer by, ItemStack tool) {
		Tree t = find(level, cut);
		if (t == null) return null;
		Vec3 w = new Vec3(way.x, 0, way.z);
		if (w.lengthSqr() < 1e-6) w = new Vec3(0, 0, 1);
		w = w.normalize();
		float wayDeg = (float) Math.toDegrees(Math.atan2(w.x, w.z));
		// The hinge: the middle of the cut, on the side it falls to (across the trunk, however thick).
		double reach = 0;
		for (BlockPos p : t.layer) reach = Math.max(reach, (p.getX() + 0.5 - (cut.getX() + 0.5)) * w.x + (p.getZ() + 0.5 - (cut.getZ() + 0.5)) * w.z);
		Vec3 hinge = new Vec3(cut.getX() + 0.5 + w.x * (reach + 0.5), cut.getY() + 0.5, cut.getZ() + 0.5 + w.z * (reach + 0.5));
		List<FallingTree.Piece> pieces = new ArrayList<>();
		for (BlockPos p : t.logs) pieces.add(new FallingTree.Piece(real(level, p), p.getX() - cut.getX(), p.getY() - cut.getY(), p.getZ() - cut.getZ(), true));
		for (BlockPos p : t.leaves) pieces.add(new FallingTree.Piece(level.getBlockState(p), p.getX() - cut.getX(), p.getY() - cut.getY(), p.getZ() - cut.getZ(), false));
		// The cut layer goes to drops at once (the kerf), the rest leaves the world for the falling piece.
		for (BlockPos p : t.layer) level.destroyBlock(p, true, by, 512);
		for (BlockPos p : t.logs) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		for (BlockPos p : t.leaves) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		FallingTree e = new FallingTree(Toolkit.FALLING_TREE, level);
		e.setPos(hinge);
		float tall = t.top - cut.getY() + 1;
		e.setup(cut, pieces, wayDeg, tall, 90, (int) level.getGameTime(), by, tool);
		e.setup(cut, pieces, wayDeg, tall, landing(level, e), (int) level.getGameTime(), by, tool);
		level.addFreshEntity(e);
		level.playSound(null, cut.getX() + 0.5, cut.getY() + 1.5, cut.getZ() + 0.5, ToolSounds.TREE_CREAK, SoundSource.BLOCKS, 1.6f, 0.85f + level.getRandom().nextFloat() * 0.2f);
		return e;
	}

	/** The first lean (degrees) at which a log would sit in solid ground; at most a little past flat. */
	static float landing(ServerLevel level, FallingTree e) {
		List<FallingTree.Piece> logs = new ArrayList<>();
		for (FallingTree.Piece p : e.pieces()) if (p.log()) logs.add(p);
		for (int a = 4; a <= 100; a++) {
			for (FallingTree.Piece p : logs) {
				Vec3 at = e.placed(p, a);
				BlockPos b = BlockPos.containing(at.x, at.y - 0.45, at.z);
				BlockState s = level.getBlockState(b);
				if (!s.isAir() && !s.is(BlockTags.LEAVES) && !s.getCollisionShape(level, b).isEmpty()) return a - 1;
			}
		}
		return 100;
	}
}
