package com.sparky.lanternring.trees.rip;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 🌳 TREERIP (J, 16 Dec: "we may need roots in the ground to rip it from"): every tree has a root ball under its trunk, grown
 * the same way every time from where the tree stands (so a tree's roots are its own, not rolled at the rip), sized by its
 * kind: a birch a few shallow strands, an oak more and wider, a dark oak deep, and a two-by-two trunk (a redwood: giant
 * spruce, jungle) a huge ball. Roots only run through soil (dirt, grass, sand, gravel, mud, clay); rock stops them. A rip
 * tears up the roots and a ring of soil round the trunk with them, leaving the crater.
 */
public final class TreeRoots {
	/** The roots (in the ground, under the trunk) and the soil torn up round the trunk. */
	public record Ball(List<BlockPos> roots, List<BlockPos> soil) {
	}

	/** A kind's own roots: how many strands, how deep, how far out. */
	public record Kind(int strands, int depth, int spread) {
	}

	private TreeRoots() {
	}

	public static Kind kind(BlockState log, int trunkBlocks) {
		Block b = log.getBlock();
		Kind k;
		if (b == Blocks.BIRCH_LOG || b == Blocks.STRIPPED_BIRCH_LOG) k = new Kind(4, 2, 1);
		else if (b == Blocks.OAK_LOG || b == Blocks.STRIPPED_OAK_LOG) k = new Kind(6, 2, 2);
		else if (b == Blocks.SPRUCE_LOG || b == Blocks.STRIPPED_SPRUCE_LOG) k = new Kind(6, 2, 2);
		else if (b == Blocks.JUNGLE_LOG || b == Blocks.STRIPPED_JUNGLE_LOG) k = new Kind(7, 3, 2);
		else if (b == Blocks.DARK_OAK_LOG || b == Blocks.PALE_OAK_LOG) k = new Kind(9, 3, 2);
		else if (b == Blocks.ACACIA_LOG) k = new Kind(6, 3, 2);
		else if (b == Blocks.CHERRY_LOG) k = new Kind(5, 2, 2);
		else if (b == Blocks.MANGROVE_LOG) k = new Kind(5, 2, 1);
		else k = new Kind(5, 2, 2);
		// Redwoods (a trunk two across or more): a huge ball, deep and wide.
		if (trunkBlocks >= 4) k = new Kind(k.strands * 4 + 6, k.depth + 2, k.spread + 3);
		return k;
	}

	/** Soil a root can run through and a rip tears up. */
	public static boolean soil(BlockState s) {
		return s.is(BlockTags.SUBSTRATE_OVERWORLD) || s.is(BlockTags.SAND) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY) || s.is(Blocks.MUD)
				|| s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.FARMLAND) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.SUSPICIOUS_GRAVEL);
	}

	/** The seed a tree's roots grow from: its trunk's base. */
	public static long seed(BlockPos base) {
		return base.asLong() * 0x9E3779B97F4A7C15L ^ 0x5DEECE66DL;
	}

	/**
	 * The root ball of the tree whose trunk's bottom layer is {@code layer} (the lowest logs), grown from {@code seed}. Only
	 * soil blocks; at most a few hundred.
	 */
	public static Ball grow(Level level, List<BlockPos> layer, BlockState log, long seed) {
		Kind k = kind(log, layer.size());
		RandomSource r = RandomSource.create(seed);
		int strands = Math.max(0, (int) Math.round(k.strands * RipTuning.ROOTS.get()));
		int depth = Math.max(1, (int) Math.round(k.depth * RipTuning.ROOT_DEPTH.get()));
		double cx = 0, cz = 0;
		int baseY = Integer.MAX_VALUE;
		for (BlockPos p : layer) {
			cx += p.getX() + 0.5;
			cz += p.getZ() + 0.5;
			baseY = Math.min(baseY, p.getY());
		}
		cx /= layer.size();
		cz /= layer.size();
		Set<BlockPos> roots = new LinkedHashSet<>();
		// The tap: straight down under each trunk block, as deep as the kind goes.
		for (BlockPos p : layer) {
			for (int d = 1; d <= depth; d++) {
				BlockPos q = new BlockPos(p.getX(), baseY - d, p.getZ());
				if (!soil(level.getBlockState(q))) break;
				roots.add(q);
			}
		}
		// The strands: from under the trunk, out and down, each its own way.
		for (int i = 0; i < strands && roots.size() < 400; i++) {
			BlockPos start = layer.get(r.nextInt(layer.size()));
			BlockPos at = new BlockPos(start.getX(), baseY - 1, start.getZ());
			if (!soil(level.getBlockState(at))) continue;
			roots.add(at);
			double ang = r.nextDouble() * Math.PI * 2;
			int len = 1 + r.nextInt(k.spread + depth + 1);
			double fx = start.getX() + 0.5, fz = start.getZ() + 0.5;
			int y = at.getY();
			for (int s = 0; s < len; s++) {
				// Out from the trunk, a little wander; down now and then, never deeper than the kind goes.
				ang += (r.nextDouble() - 0.5) * 0.8;
				fx += Math.cos(ang);
				fz += Math.sin(ang);
				if (r.nextFloat() < 0.45f && baseY - y < depth + 1) y--;
				BlockPos q = new BlockPos((int) Math.floor(fx), y, (int) Math.floor(fz));
				double out = Math.hypot(q.getX() + 0.5 - cx, q.getZ() + 0.5 - cz);
				if (out > k.spread + 1.5 + Math.sqrt(layer.size()) || !soil(level.getBlockState(q))) break;
				roots.add(q);
			}
		}
		// The soil round the trunk at its foot tears up with it (the crater's lip).
		List<BlockPos> soil = new ArrayList<>();
		int ring = RipTuning.CRATER.i() + (layer.size() >= 4 ? 1 : 0);
		for (BlockPos p : layer) {
			for (int dx = -ring; dx <= ring; dx++)
				for (int dz = -ring; dz <= ring; dz++) {
					BlockPos q = new BlockPos(p.getX() + dx, baseY - 1, p.getZ() + dz);
					if (roots.contains(q) || soil.contains(q)) continue;
					boolean under = false;
					for (BlockPos t : layer) if (t.getX() == q.getX() && t.getZ() == q.getZ()) under = true;
					if (!under && r.nextFloat() > 0.75f) continue;
					if (!soil(level.getBlockState(q)) || !open(level, q)) continue;
					soil.add(q);
				}
		}
		return new Ball(new ArrayList<>(roots), soil);
	}

	/** Open to the sky side (air, a plant or snow over it): a surface block a rip can tear. */
	private static boolean open(Level level, BlockPos q) {
		BlockState up = level.getBlockState(q.relative(Direction.UP));
		return up.isAir() || up.canBeReplaced() || up.is(BlockTags.LOGS);
	}
}
