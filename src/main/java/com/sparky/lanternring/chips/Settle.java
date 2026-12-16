package com.sparky.lanternring.chips;

import com.sparky.lanternring.ModRegistry;
import com.sparky.lanternring.block.CarvedBlock;
import com.sparky.lanternring.block.CarvedBlockEntity;
import com.sparky.lanternring.wound.BlockChips;
import com.sparky.lanternring.wound.ChipGrid;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * 🧱 CHIPFALL item 3: what still hangs on something. Each block (and each separate piece left of a cut block) is a node; two
 * nodes are joined where their faces touch. From every marked block it walks what is joined to it, down first: reaching
 * the world's floor, something that cannot fall (bedrock, a chest, a door), or more than {@link #HOLDS} nodes means it
 * holds. A group that reaches none of those hangs on nothing and falls, each block and piece of it as a {@link FallingPiece}.
 */
public final class Settle {
	/** A group this big holds: it is the ground, or a building too big to fall from one hit. */
	public static final int HOLDS = 1500;

	/** One block, or one piece of a cut block ({@code piece} its index, -1 a whole block). */
	record Node(BlockPos pos, int piece) {
	}

	private Settle() {
	}

	/** Walks from every start; drops what hangs on nothing. Returns how many pieces fell. */
	public static int run(ServerLevel level, Set<BlockPos> starts) {
		Map<BlockPos, List<ChipGrid>> pieces = new HashMap<>();
		Map<Node, Boolean> known = new HashMap<>();
		List<List<Node>> falling = new ArrayList<>();
		for (BlockPos s : starts) {
			List<ChipGrid> here = pieces(level, s, pieces);
			if (here == null) continue;
			for (int i = 0; i < Math.max(1, here.size()); i++) {
				Node start = new Node(s, here.isEmpty() ? -1 : i);
				if (known.containsKey(start)) continue;
				List<Node> group = new ArrayList<>();
				boolean holds = walk(level, start, pieces, known, group);
				for (Node n : group) known.put(n, holds);
				if (!holds) falling.add(group);
			}
		}
		int fell = 0;
		for (List<Node> g : falling) fell += drop(level, g, pieces);
		return fell;
	}

	/** Can this block be part of what holds up or falls? Air, water, plants and the like are not. */
	static boolean solid(ServerLevel level, BlockPos pos, BlockState s) {
		return !s.isAir() && !s.canBeReplaced() && !s.getCollisionShape(level, pos).isEmpty();
	}

	/** Things that never fall: unbreakable blocks, blocks with insides (not a cut block), two-block things. */
	static boolean fixed(ServerLevel level, BlockPos pos, BlockState s) {
		if (pos.getY() <= level.getMinY()) return true;
		// Just put down by a fall: it rests where it landed (a piece on a different block's partial top would fall forever).
		if (Chips.justLanded(level, pos)) return true;
		if (s.getDestroySpeed(level, pos) < 0) return true;
		if (s.hasBlockEntity() && !(s.getBlock() instanceof CarvedBlock)) return true;
		return s.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || s.hasProperty(BlockStateProperties.BED_PART) || s.is(Blocks.PISTON_HEAD)
				|| s.is(Blocks.MOVING_PISTON) || s.is(Blocks.END_PORTAL_FRAME) || s.is(Blocks.NETHER_PORTAL);
	}

	/** The pieces left of a cut block (an empty list for a whole one), or null when nothing solid is there. */
	static List<ChipGrid> pieces(ServerLevel level, BlockPos pos, Map<BlockPos, List<ChipGrid>> cache) {
		if (cache.containsKey(pos)) return cache.get(pos);
		BlockState s = level.getBlockState(pos);
		List<ChipGrid> out = null;
		if (s.getBlock() instanceof CarvedBlock) {
			if (level.getBlockEntity(pos) instanceof CarvedBlockEntity c && c.grid().count() > 0) out = c.grid().pieces();
		} else if (solid(level, pos, s)) out = List.of();
		cache.put(pos.immutable(), out);
		return out;
	}

	private static ChipGrid shape(Node n, Map<BlockPos, List<ChipGrid>> cache) {
		return n.piece < 0 ? null : cache.get(n.pos).get(n.piece);
	}

	/** Gathers everything joined to {@code start} into {@code group}; true when it holds. */
	private static boolean walk(ServerLevel level, Node start, Map<BlockPos, List<ChipGrid>> cache, Map<Node, Boolean> known, List<Node> group) {
		ArrayDeque<Node> todo = new ArrayDeque<>();
		Map<Node, Boolean> seen = new LinkedHashMap<>();
		todo.push(start);
		seen.put(start, true);
		boolean holds = false;
		while (!todo.isEmpty()) {
			Node n = todo.pop();
			group.add(n);
			if (group.size() > HOLDS) {
				holds = true;
				break;
			}
			if (fixed(level, n.pos, level.getBlockState(n.pos))) {
				holds = true;
				break;
			}
			ChipGrid mine = shape(n, cache);
			// Up first onto the stack, down last, so the walk goes down first and finds the ground soon.
			for (int k = 5; k >= 0; k--) {
				Direction d = ORDER[k];
				BlockPos q = n.pos.relative(d);
				List<ChipGrid> there = pieces(level, q, cache);
				if (there == null) continue;
				for (int i = 0; i < Math.max(1, there.size()); i++) {
					Node m = new Node(q, there.isEmpty() ? -1 : i);
					if (seen.containsKey(m)) continue;
					ChipGrid theirs = there.isEmpty() ? null : there.get(i);
					boolean joined = mine == null ? theirs == null || theirs.joins(d.getOpposite().ordinal(), null) : mine.joins(d.ordinal(), theirs);
					if (!joined) continue;
					Boolean k2 = known.get(m);
					if (k2 != null && k2) {
						holds = true;
						break;
					}
					seen.put(m, true);
					todo.push(m);
				}
				if (holds) break;
			}
			if (holds) break;
		}
		if (holds) group.addAll(todo);
		return holds;
	}

	/** Down is looked at first: it is pushed last. */
	private static final Direction[] ORDER = {Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST, Direction.UP};

	/** Every block and piece of a group that hangs on nothing falls; returns how many fell. */
	private static int drop(ServerLevel level, List<Node> group, Map<BlockPos, List<ChipGrid>> cache) {
		// What each block keeps (its pieces that do not fall) and what goes.
		Map<BlockPos, List<ChipGrid>> going = new LinkedHashMap<>();
		for (Node n : group) going.computeIfAbsent(n.pos, k -> new ArrayList<>()).add(shape(n, cache));
		Vec3 mid = Vec3.ZERO;
		int fell = 0;
		BlockState loud = null;
		for (Map.Entry<BlockPos, List<ChipGrid>> e : going.entrySet()) {
			BlockPos pos = e.getKey();
			BlockState s = level.getBlockState(pos);
			BlockState real = CarvedBlock.real(level, pos, s);
			if (loud == null) loud = real;
			mid = mid.add(Vec3.atCenterOf(pos));
			if (e.getValue().contains(null)) {
				// A whole block.
				if (s.getBlock() instanceof CarvedBlock) continue;
				level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
				FallingPiece.spawn(level, pos, s, ChipGrid.full());
				fell++;
				continue;
			}
			if (!(level.getBlockEntity(pos) instanceof CarvedBlockEntity c)) continue;
			ChipGrid left = c.grid().copy();
			for (ChipGrid g : e.getValue()) {
				left = minus(left, g);
				if (g.left() < BlockChips.CRUMBLE) ChipSounds.crumble(level, Vec3.atCenterOf(pos), real, g.count());
				else {
					FallingPiece.spawn(level, pos, real, g);
					fell++;
				}
			}
			if (left.count() == 0) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
			else c.set(real, left);
		}
		// Neighbours learn their support is gone only now, all at once (torches drop, sand falls).
		for (BlockPos pos : going.keySet()) level.updateNeighborsAt(pos, Blocks.AIR);
		if (fell > 0 && loud != null) ChipSounds.fall(level, mid.scale(1.0 / going.size()), loud, fell);
		return fell;
	}

	/** {@code a} with {@code b}'s sixteenths taken out. */
	static ChipGrid minus(ChipGrid a, ChipGrid b) {
		return a.minus(b);
	}
}
